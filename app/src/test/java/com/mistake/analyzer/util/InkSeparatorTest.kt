package com.mistake.analyzer.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 印刷体 / 手写笔迹分离。
 *
 * 这里用构造出来的像素验证「什么情况该分离、什么情况必须放弃」。
 * 特别要守住反向的那几条：整页都是彩笔时不能乱删、黑笔铅笔时不能假装能分，
 * 因为这两类错误都会直接把用户的题目弄没。
 */
class InkSeparatorTest {

    private val width = 60
    private val height = 40

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF141414.toInt()
    private val blue = 0xFF1E28A0.toInt()
    private val red = 0xFFC81E1E.toInt()
    private val gray = 0xFF787878.toInt()

    private fun canvas(): IntArray = IntArray(width * height) { white }

    private fun fill(
        pixels: IntArray,
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        color: Int
    ) {
        for (y in y1 until y2) {
            for (x in x1 until x2) {
                pixels[y * width + x] = color
            }
        }
    }

    private fun colorAt(pixels: IntArray, x: Int, y: Int) = pixels[y * width + x]

    @Test
    fun printedBlackOnlyIsLeftUntouched() {
        val pixels = canvas()
        fill(pixels, 4, 4, 56, 12, black)

        val result = InkSeparator.separate(pixels, width, height)

        assertFalse("只有黑色印刷体时不该做任何删改", result.applied)
        assertEquals(0, result.removedPixels)
        assertEquals(black, colorAt(pixels, 10, 6))
        assertTrue(result.note.contains("黑笔"))
    }

    @Test
    fun blueHandwritingIsRemovedWhilePrintedTextSurvives() {
        val pixels = canvas()
        fill(pixels, 4, 4, 56, 12, black)   // 印刷题目
        fill(pixels, 4, 20, 56, 30, blue)   // 学生作答

        val result = InkSeparator.separate(pixels, width, height)

        assertTrue("黑白蓝并存时应当分离", result.applied)
        assertTrue(result.removedPixels > 0)

        assertEquals("印刷体必须原样保留", black, colorAt(pixels, 10, 6))
        assertEquals("蓝笔必须被涂白", white, colorAt(pixels, 10, 24))
    }

    @Test
    fun redHandwritingIsRemovedToo() {
        val pixels = canvas()
        fill(pixels, 4, 4, 56, 12, black)
        fill(pixels, 4, 20, 56, 30, red)

        val result = InkSeparator.separate(pixels, width, height)

        assertTrue(result.applied)
        assertEquals(black, colorAt(pixels, 10, 6))
        assertEquals(white, colorAt(pixels, 10, 24))
    }

    @Test
    fun pageThatIsMostlyHandwritingIsNotStripped() {
        // 整页几乎都是蓝笔，只有一点黑色标题：这种页面一删就全没了
        val pixels = canvas()
        fill(pixels, 4, 2, 56, 6, black)
        fill(pixels, 4, 10, 56, 38, blue)

        val result = InkSeparator.separate(pixels, width, height)

        assertFalse("彩笔占绝大多数时必须放弃分离", result.applied)
        assertEquals("不能把整页涂白", blue, colorAt(pixels, 10, 20))
        assertTrue(result.note.contains("彩色笔迹为主"))
    }

    @Test
    fun grayPencilCannotBeSeparatedFromPrint() {
        val pixels = canvas()
        fill(pixels, 4, 4, 56, 12, black)
        fill(pixels, 4, 20, 56, 30, gray)

        val result = InkSeparator.separate(pixels, width, height)

        assertFalse("铅笔是中性灰，颜色上无法与印刷体区分", result.applied)
        assertEquals(gray, colorAt(pixels, 10, 24))
    }

    @Test
    fun tinyAmountOfColoredInkIsIgnored() {
        val pixels = canvas()
        fill(pixels, 4, 4, 56, 36, black)
        fill(pixels, 4, 4, 6, 6, blue) // 只占极少数像素

        val result = InkSeparator.separate(pixels, width, height)

        assertFalse("零星彩色像素不足以判定存在手写", result.applied)
    }

    @Test
    fun invalidSizeIsRejectedWithoutCrash() {
        val result = InkSeparator.separate(IntArray(4), 10, 10)

        assertFalse(result.applied)
        assertTrue(result.note.isNotBlank())
    }

    @Test
    fun otsuSplitsBimodalHistogram() {
        val values = IntArray(100) { if (it < 50) 30 else 240 }

        val threshold = InkSeparator.otsuThreshold(values)

        assertTrue("阈值应落在两峰之间，实际为 $threshold", threshold >= 30 && threshold < 240)
    }

    @Test
    fun blankPageProducesNoInk() {
        val pixels = canvas() // 全白

        val result = InkSeparator.separate(pixels, width, height)

        assertFalse(result.applied)
        assertEquals(0, result.inkPixels)
    }
}
