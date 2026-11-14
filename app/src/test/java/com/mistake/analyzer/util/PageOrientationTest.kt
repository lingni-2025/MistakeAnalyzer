package com.mistake.analyzer.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面方向判断。
 *
 * 这个判断错了代价不小：横排页面被误判成旋转，会白跑两次识别；
 * 旋转页面没被识别出来，图注就会漏进题干、裁剪也会跟着偏。
 */
class PageOrientationTest {

    @Test
    fun normalHorizontalLinesAreNotRotated() {
        val aspects = listOf(12.5f, 9.0f, 15.2f, 7.8f, 11.0f)

        assertFalse(PageOrientation.looksRotated(aspects))
    }

    @Test
    fun verticalLinesMeanThePageIsRotated() {
        // 被转 90° 之后，一行的宽高比会反转成 0.1 左右
        val aspects = listOf(0.08f, 0.11f, 0.09f, 0.1f, 0.07f)

        assertTrue(PageOrientation.looksRotated(aspects))
    }

    @Test
    fun tooFewLinesIsNotEnoughEvidence() {
        assertFalse(
            "只有一两行时不该武断判成旋转",
            PageOrientation.looksRotated(listOf(0.1f, 0.1f))
        )
    }

    @Test
    fun aFewOddLinesDoNotFlipTheVerdict() {
        // 竖排的图注可能夹在横排正文里，中位数不会被它们带偏
        val aspects = listOf(12.0f, 0.1f, 11.0f, 0.12f, 13.0f, 10.5f)

        assertFalse(PageOrientation.looksRotated(aspects))
    }

    @Test
    fun invalidValuesAreIgnored() {
        val aspects = listOf(0f, -3f, Float.NaN, Float.POSITIVE_INFINITY, 12f, 10f, 11f)

        assertFalse(PageOrientation.looksRotated(aspects))
    }

    @Test
    fun medianHandlesEvenAndOddSizes() {
        assertEquals(2f, PageOrientation.median(listOf(1f, 2f, 3f)), 0.001f)
        assertEquals(2.5f, PageOrientation.median(listOf(1f, 2f, 3f, 4f)), 0.001f)
        assertEquals(0f, PageOrientation.median(emptyList()), 0.001f)
    }

    @Test
    fun uprightPageKeepsZeroRotation() {
        val best = PageOrientation.pickBest(
            listOf(PageOrientation.Candidate(degrees = 0, medianAspect = 8.2f, charCount = 300))
        )

        assertEquals(0, best?.degrees)
    }

    @Test
    fun sidewaysPagePrefersTheRotationWithHorizontalLines() {
        // 真实日志：横躺时字数反而更多（282），但行框是竖的（0.2）；
        // 转正后字数少一点（279），行框却是横的。必须选转正的那个。
        val best = PageOrientation.pickBest(
            listOf(
                PageOrientation.Candidate(degrees = 0, medianAspect = 0.20f, charCount = 282),
                PageOrientation.Candidate(degrees = 90, medianAspect = 6.5f, charCount = 271),
                PageOrientation.Candidate(degrees = 270, medianAspect = 7.1f, charCount = 279)
            )
        )

        assertEquals("应选行框横排、字数更多的 270°", 270, best?.degrees)
    }

    @Test
    fun betweenTwoHorizontalCandidatesMoreCharsWins() {
        val best = PageOrientation.pickBest(
            listOf(
                PageOrientation.Candidate(degrees = 90, medianAspect = 6.0f, charCount = 120),
                PageOrientation.Candidate(degrees = 270, medianAspect = 6.0f, charCount = 260)
            )
        )

        assertEquals(270, best?.degrees)
    }

    @Test
    fun whenNothingIsHorizontalFallBackToCharCount() {
        val best = PageOrientation.pickBest(
            listOf(
                PageOrientation.Candidate(degrees = 0, medianAspect = 0.4f, charCount = 50),
                PageOrientation.Candidate(degrees = 90, medianAspect = 0.6f, charCount = 180)
            )
        )

        assertEquals(90, best?.degrees)
    }

    @Test
    fun emptyCandidateListIsHandled() {
        assertEquals(null, PageOrientation.pickBest(emptyList()))
    }
}
