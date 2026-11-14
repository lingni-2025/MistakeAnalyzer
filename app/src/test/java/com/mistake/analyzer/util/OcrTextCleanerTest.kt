package com.mistake.analyzer.util

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * OCR 文本清理。
 *
 * 识别结果会直接填进题目的输入框，清理不当会让用户面对一堆空行和
 * 全角空格，还得手动收拾。
 */
class OcrTextCleanerTest {

    @Test
    fun dropsBlankLines() {
        val raw = "第一行\n\n\n第二行\n   \n第三行"

        assertEquals("第一行\n第二行\n第三行", OcrTextCleaner.clean(raw))
    }

    @Test
    fun trimsEachLine() {
        val raw = "   解方程   \n\t 求 x 的值 \t"

        assertEquals("解方程\n求 x 的值", OcrTextCleaner.clean(raw))
    }

    @Test
    fun collapsesRunsOfSpacesIntoOne() {
        val raw = "x    +    y   =   10"

        assertEquals("x + y = 10", OcrTextCleaner.clean(raw))
    }

    @Test
    fun convertsIdeographicSpaceToHalfWidth() {
        // 中文 OCR 经常输出全角空格，留着会让公式看起来间距异常
        val raw = "已知\u3000\u3000a > 0"

        assertEquals("已知 a > 0", OcrTextCleaner.clean(raw))
    }

    @Test
    fun keepsLineBreaksBecauseQuestionsAreMultiLine() {
        // 刻意不合并跨行内容：题目本身就是分行的
        val raw = "（1）求 a 的值\n（2）求 b 的取值范围"

        assertEquals("（1）求 a 的值\n（2）求 b 的取值范围", OcrTextCleaner.clean(raw))
    }

    @Test
    fun emptyInputStaysEmpty() {
        assertEquals("", OcrTextCleaner.clean(""))
        assertEquals("", OcrTextCleaner.clean("\n\n   \n"))
    }

    @Test
    fun handlesWindowsLineEndings() {
        // 部分来源的文本带 \r，不能让它混进结果里
        val raw = "第一行\r\n第二行\r\n"

        assertEquals("第一行\n第二行", OcrTextCleaner.clean(raw))
    }
}
