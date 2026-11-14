package com.mistake.analyzer.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「建议云端转写」的触发条件。
 *
 * 这个判据最容易犯的错是**过度打扰**：满页普通文字也弹提示，用户很快就会
 * 无视所有提示。所以用例里普通叙述必须不触发，只有真含公式符号的才触发。
 */
class OcrRiskDetectorTest {

    @Test
    fun equationWithLostSuperscriptIsFlagged() {
        // 真实遇到过的输出：x² 被读成 x2
        val result = OcrRiskDetector.assess("18. 解方程:x2-5x + 6=0")

        assertTrue("丢上标的方程应当建议云端转写", result.suspicious)
        assertTrue(result.reasons.any { it.contains("上标") })
    }

    @Test
    fun angleSymbolMisreadAsDigitIsFlagged() {
        // 真实遇到过的输出：∠C 被读成 2C，° 还在
        val result = OcrRiskDetector.assess(
            "12. 如图,在直角三角形 ABC中,\n2C= 90°, AC = 6, BC = 8,"
        )

        assertTrue(result.suspicious)
        assertTrue(result.reasons.any { it.contains("符号") })
    }

    @Test
    fun plainChineseNarrativeIsNotFlagged() {
        val result = OcrRiskDetector.assess("今天天气很好，我们一起去公园散步，回来时还买了些水果。")

        assertFalse("普通叙述不该被打扰", result.suspicious)
    }

    @Test
    fun geometrySentenceWithoutSymbolsIsNotFlagged() {
        val result = OcrRiskDetector.assess("求斜边 AB 上的高 CD 的长度。")

        assertFalse("没有符号与算式的纯文字不该触发", result.suspicious)
    }

    @Test
    fun simpleAssignmentIsNotFlagged() {
        // 只有一处 a=3，本地 OCR 通常读得对，不值得打扰
        val result = OcrRiskDetector.assess("已知 a=3，b=4，求 c 的值。")

        assertFalse("简单赋值不该触发", result.suspicious)
    }

    @Test
    fun trigExpressionWithDegreeIsFlagged() {
        val result = OcrRiskDetector.assess("sin30° = 0.5")

        assertTrue(result.suspicious)
    }

    @Test
    fun fractionIsFlaggedAsWeakSignal() {
        val result = OcrRiskDetector.assess("计算 1/2 + 1/3 的结果")

        // 只有分数这一条弱信号，单独不足以触发
        assertFalse("单一弱信号不应触发", result.suspicious)
    }

    @Test
    fun blankTextIsNotFlagged() {
        assertFalse(OcrRiskDetector.assess("").suspicious)
        assertFalse(OcrRiskDetector.assess("   \n ").suspicious)
    }

    @Test
    fun reasonsExplainWhyTheSuggestionAppeared() {
        val result = OcrRiskDetector.assess("12. 如图, 2C= 90°, AC = 6")

        assertTrue("必须能解释原因，否则用户不知道为何被建议", result.reasons.isNotEmpty())
    }

    @Test
    fun textAloneCannotCatchPureChineseMisreads() {
        // 这张真实生物题照片的 OCR 输出里有大量错字
        // （破基对←碱基对、気基酸←氨基酸、核糖体休←核糖体），
        // 但它**不含任何公式或符号信号**，只看内容判断不出来 —— 这是内容线索的边界。
        val text = """
            以分离,形成 RNA-DNA杂交体
            :若过程③合成的蛋白质由 60个気基酸构成,则控
            个破基对。
            (2)图甲过程③中,核糖体休移动方问为
        """.trimIndent()

        assertFalse(OcrRiskDetector.assess(text).suspicious)
    }

    @Test
    fun lowConfidenceLinesCatchPureChineseMisreads() {
        // 同一段文字，加上 ML Kit 的逐行置信度（实测这些行只有 0.57~0.64）就能识别出来
        val text = "个破基对。(2)图甲过程③中,核糖体休移动方问为"
        val confidences = listOf(0.57f, 0.59f, 0.64f, 0.62f, 0.85f)

        val result = OcrRiskDetector.assess(text, confidences)

        assertTrue("多数行把握偏低时应建议云端转写", result.suspicious)
        assertTrue(result.reasons.any { it.contains("把握") })
    }

    @Test
    fun highConfidenceTextIsNotFlagged() {
        val result = OcrRiskDetector.assess(
            text = "今天天气很好，我们一起去公园散步。",
            lineConfidences = listOf(0.93f, 0.88f, 0.91f)
        )

        assertFalse("识别得好的页面不该被打扰", result.suspicious)
    }

    @Test
    fun zeroConfidencesAreIgnored() {
        // 某些情况下置信度可能全为 0（模型不提供），此时不应据此判断
        val result = OcrRiskDetector.assess("今天天气很好", listOf(0f, 0f, 0f))

        assertFalse(result.suspicious)
    }
}
