package com.mistake.analyzer.domain

/**
 * 把两套识别引擎的逐行结果合并成一份。
 *
 * 动机：实测两个引擎各有所长 ——
 * - PaddleOCR 认得准（`碱基对`、`造血干细胞`、`移动方向` 都对），但偶尔整行漏检；
 * - ML Kit 有些行能检出（Paddle 漏的那行它读到了），但文字里错字多。
 *
 * 所以取并集：**同一位置以 Paddle 的文字为准，只被 ML Kit 检出的行补进来**。
 * 这样既拿到 Paddle 的准确率，又不丢 Paddle 漏掉的行。
 */
object LineMerger {

    /** 一行文字 + 包围盒 + 可信度。两个引擎的结果都归一化成它。 */
    data class Line(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val confidence: Float
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val centerY: Int get() = (top + bottom) / 2
        val centerX: Int get() = (left + right) / 2
        val charCount: Int get() = text.trim().length
    }

    /**
     * @param paddle 主引擎（PaddleOCR）的结果，文字更准。
     * @param mlkit 备用引擎的结果，召回更全但错字多。
     * @param coverageThreshold 被 Paddle 覆盖到该比例以上即视为同一行、不再补入。
     *   取 0.9 是"几乎完全重合"的意思：只有部分重合的行仍有新内容，
     *   交给 [stripKnownPrefix] 剥掉重复部分后保留。
     * @param minFallbackChars 从 ML Kit 补进来的行至少要有这么多字。
     *   按单字补是没意义的（图注、碎片噪声），真正漏掉的是一整行提问。
     */
    fun merge(
        paddle: List<Line>,
        mlkit: List<Line>,
        coverageThreshold: Float = 0.9f,
        minFallbackChars: Int = 3
    ): List<Line> {
        val merged = mutableListOf<Line>()
        merged += paddle

        for (candidate in mlkit) {
            // 与所有 Paddle 框的交集之和占自身面积的比例。
            // 用"总和"而不是"单个最大"，是为了处理两种切分不一致的情况：
            // Paddle 把一个视觉行切成两块时，ML Kit 的整行会被加起来覆盖满。
            val area = area(candidate).toLong()
            if (area <= 0L) continue
            var covered = 0L
            for (existing in paddle) {
                covered += intersectionArea(candidate, existing)
            }
            if (covered.toFloat() / area.toFloat() >= coverageThreshold) continue

            // ML Kit 有时把两条视觉行并成一个框（例如把上一行和这一行并在一起）。
            // 那它补进来时会把已有行的文字重复一遍，所以先剥掉重复前缀。
            val text = stripKnownPrefix(candidate.text, paddle)
            if (text.trim().length < minFallbackChars) continue

            // 剥完前缀还可能是"同一行的错字版本"（造血王细胞 / 造血干细胞）。
            // 位置判据实测不够稳（两边的框几何差异大），所以退回按文字相似度判重。
            val clearlySameLine = paddle.any {
                similarity(it.text, text) >= TEXT_SIMILARITY_THRESHOLD
            }
            // 短行相似度容易卡在门槛下（「CE个破基对。」vs「个碱基对。」是 0.67），
            // 这类放宽门槛，但要求两框确实重合，避免误删真正不同的相邻行。
            val probablySameLine = paddle.any { existing ->
                similarity(existing.text, text) >= LOOSE_SIMILARITY_THRESHOLD &&
                    overlapRatio(candidate, existing) >= 0.4f
            }
            if (clearlySameLine || probablySameLine) continue

            merged += candidate.copy(text = text)
        }

        return merged.sortedWith(
            compareBy<Line> { it.centerY / rowTolerance(merged) }
                .thenBy { it.centerX }
        )
    }

    /** 同一行的判定容差：用行高的中位数，避免用平均值被超长行带偏。 */
    private fun rowTolerance(lines: List<Line>): Int {
        val heights = lines.map { it.height }.filter { it > 0 }.sorted()
        if (heights.isEmpty()) return 16
        val median = heights[heights.size / 2]
        return (median / 2).coerceAtLeast(8)
    }

    /**
     * 剥掉开头与已知行重复的那一段。
     *
     * 例：ML Kit 给出「过程③特有的碱基配对方式为 :若过程③合成的蛋白质…」，
     * 前半段 Paddle 已经单独识别过，不剥掉就会在题干里重复出现。
     */
    private fun stripKnownPrefix(text: String, paddle: List<Line>): String {
        var current = text.trim()
        // 反复剥：可能连着并了好几行
        while (true) {
            val matched = paddle
                .map { it.text.trim() }
                .filter { it.isNotEmpty() && current.startsWith(it) && it.length < current.length }
                .maxByOrNull { it.length } ?: return current
            current = current.removePrefix(matched).trim()
        }
    }

    /**
     * 两段文字的相似度：公共字符数除以较长者的长度。
     *
     * 只是用来判"这两行是不是同一行"，不做任何纠错。
     */
    private fun similarity(a: String, b: String): Float {
        val x = a.filter { !it.isWhitespace() }
        val y = b.filter { !it.isWhitespace() }
        if (x.isEmpty() || y.isEmpty()) return 0f

        val pool = HashMap<Char, Int>()
        for (c in y) pool[c] = (pool[c] ?: 0) + 1
        var common = 0
        for (c in x) {
            val remaining = pool[c] ?: 0
            if (remaining > 0) {
                common++
                pool[c] = remaining - 1
            }
        }
        return common.toFloat() / maxOf(x.length, y.length)
    }

    /** 相似度达到该值即视为"同一行的错字版本"。 */
    private const val TEXT_SIMILARITY_THRESHOLD = 0.7f

    /** 放宽后的相似度门槛，需配合框重合一起判断。 */
    private const val LOOSE_SIMILARITY_THRESHOLD = 0.5f

    /** 两个框的交集占较小者面积的比例。 */
    private fun overlapRatio(a: Line, b: Line): Float {
        val intersection = intersectionArea(a, b).toLong()
        val smaller = minOf(area(a), area(b)).toLong()
        if (smaller <= 0L) return 0f
        return intersection.toFloat() / smaller.toFloat()
    }

    private fun area(line: Line): Int =
        maxOf(0, line.width) * maxOf(0, line.height)

    private fun intersectionArea(a: Line, b: Line): Int {
        val width = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val height = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (width <= 0 || height <= 0) return 0
        return width * height
    }
}
