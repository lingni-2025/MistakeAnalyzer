package com.mistake.analyzer.domain

/**
 * 判断一段 OCR 结果是否「很可能被本地识别读错了」。
 *
 * 实测本地 ML Kit 在公式与符号上确实吃力：`x²` 被读成 `双`、`∠C` 被读成 `2C`、
 * `x₁` 被读成 `x1`。云端多模态模型在这些地方明显更准，但它要 API Key、要联网、
 * 按量计费，所以不该无条件建议——只在「这段文字确实像含公式」时才提示。
 *
 * 判据刻意保持可解释：命中哪几条，就原样告诉用户为什么建议。
 */
object OcrRiskDetector {

    data class Assessment(
        val suspicious: Boolean,
        /** 命中的原因，用于拼进提示语。 */
        val reasons: List<String>,
        val score: Int
    )

    /** 分数达到该值才认为值得建议一次云端转写。 */
    private const val THRESHOLD = 3

    /** 单行置信度低于该值视为"这一行没把握"。 */
    private const val LOW_CONFIDENCE = 0.7f

    /** 没把握的行占到该比例，就整体建议改用云端。 */
    private const val LOW_CONFIDENCE_RATIO = 0.3f

    /** 本地 OCR 容易读错的数学符号。 */
    private val mathSymbols = charArrayOf(
        '∠', '°', '√', '∑', '∫', '≤', '≥', '≠', '±', '×', '÷',
        'π', 'Δ', '⊥', '∥', '≈', '∞', '²', '³', '¹', '⁴'
    )

    /** `x2`、`y1` 这种"字母紧跟单个数字"，很可能是丢掉的 `x²`。 */
    private val lostSuperscript = Regex("[A-Za-z]\\d(?![\\d.])")

    /** `2C` 这种"数字紧跟大写字母"，可能是被读错的 `∠C`。 */
    private val digitBeforeUpperCase = Regex("\\d[A-Z]")

    /** 含等号的算式。 */
    private val equation = Regex("[=＝]")

    /** 分数写法，如 `1/2`。 */
    private val fraction = Regex("\\d\\s*/\\s*\\d")

    /**
     * @param text OCR 出来的正文。
     * @param lineConfidences ML Kit 给出的逐行置信度（可以为空）。
     *
     * 两条互补的线索：
     * 1. **内容线索**：含公式符号、疑似丢上标等 —— 只在数学/物理这类页面上有效；
     * 2. **置信度线索**：纯中文页面读错时（如「破基对」「気基酸」）内容上毫无特征，
     *    但实测这些行的置信度明显偏低（0.57~0.64，而正常行 0.80+），
     *    所以用置信度兜住这类错字。
     */
    fun assess(text: String, lineConfidences: List<Float> = emptyList()): Assessment {
        if (text.isBlank()) return Assessment(false, emptyList(), 0)

        val reasons = mutableListOf<String>()
        var score = 0

        if (text.any { it in mathSymbols }) {
            score += 3
            reasons += "含数学符号"
        }
        if (lostSuperscript.containsMatchIn(text)) {
            score += 2
            reasons += "疑似丢失上标（如 x2）"
        }
        if (digitBeforeUpperCase.containsMatchIn(text)) {
            score += 1
            reasons += "数字与字母相邻（可能是读错的角符号）"
        }
        if (equation.containsMatchIn(text) && text.any { it.isDigit() }) {
            score += 2
            reasons += "含算式"
        }
        if (fraction.containsMatchIn(text)) {
            score += 1
            reasons += "含分数"
        }

        // 置信度线索：ML Kit 对中文也会给出 0~1 的分数，读错的段落明显偏低
        val usable = lineConfidences.filter { it > 0f && it.isFinite() }
        if (usable.isNotEmpty()) {
            val lowRatio = usable.count { it < LOW_CONFIDENCE }.toFloat() / usable.size
            if (lowRatio >= LOW_CONFIDENCE_RATIO) {
                score += 3
                reasons += "多数行识别把握偏低"
            }
        }

        return Assessment(score >= THRESHOLD, reasons, score)
    }
}
