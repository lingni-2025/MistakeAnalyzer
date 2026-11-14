package com.mistake.analyzer.util

/**
 * 判断页面是不是被转着拍的。
 *
 * 依据很直接：一行文字横排时包围盒是「宽 > 高」，被旋转 90° 之后就变成「高 > 宽」。
 * ML Kit 对旋转文字仍能认出一部分，所以不能靠"识别失败"来判断方向，
 * 而要看它给出的行框形状。
 *
 * 纯计算，可测。真正挑选最终方向（0/90/270 里取字符数最多的）在 [OcrService] 里做。
 */
object PageOrientation {

    /** 至少要有这么多行才敢判断方向，否则一两行文字的比例没有代表性。 */
    private const val MIN_LINES = 3

    /**
     * @param lineAspects 每一行的 宽/高 比值。
     * @return true 表示这些行看起来是竖排的（页面被转了 90°）。
     */
    fun looksRotated(lineAspects: List<Float>): Boolean {
        if (lineAspects.size < MIN_LINES) return false
        val valid = lineAspects.filter { it > 0f && it.isFinite() }
        if (valid.size < MIN_LINES) return false
        return median(valid) < 1f
    }

    /** 中位数比平均值稳：少数几行异常（如图注竖排）不该带偏整体判断。 */
    fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[mid - 1] + sorted[mid]) / 2f
        } else {
            sorted[mid]
        }
    }

    /** 一个候选方向：转过多少度、行框中位宽高比、认出的字数。 */
    data class Candidate(
        val degrees: Int,
        val medianAspect: Float,
        val charCount: Int
    )

    /**
     * 在几个候选方向里选一个。
     *
     * 只能按「行框是否横排」优先、字数次之来选。
     *
     * 关于上下颠倒（180°）：这里**判不出来**，也不要假装能判。试过三条路都不成立：
     * 1. 字数：ML Kit 对倒置中文照样读得通顺，实测字数反而更多；
     * 2. 行框比例：90° 与 270° 都会让行框变横，无法区分正反；
     * 3. 「阅读顺序 vs 行框坐标」：实测 ML Kit 的行是按图像位置排序的，
     *    不是语义阅读顺序，所以这条判据恒为假。
     *
     * 要真正自动判断需要方向分类模型（额外依赖与体积），
     * 目前的取舍是：界面提供手动旋转按钮，由用户一键纠正。
     */
    fun pickBest(candidates: List<Candidate>): Candidate? {
        if (candidates.isEmpty()) return null
        val horizontal = candidates.filter { it.medianAspect >= 1f }
        val pool = if (horizontal.isNotEmpty()) horizontal else candidates
        return pool.sortedWith(
            compareByDescending<Candidate> { it.charCount }
                .thenByDescending { it.medianAspect }
                .thenBy { it.degrees }
        ).first()
    }
}
