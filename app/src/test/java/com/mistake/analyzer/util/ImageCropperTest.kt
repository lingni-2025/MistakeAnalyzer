package com.mistake.analyzer.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 裁剪框的坐标换算。
 *
 * 这块必须测：显示坐标到原图坐标之间隔着缩放和居中偏移，
 * 算错了会裁出整体偏移的图，而在真机上很难一眼看出问题。
 */
class ImageCropperTest {

    private val tolerance = 0.5f

    // ---------------------------------------------------------- displayBounds

    @Test
    fun wideImageLeavesBlankBarsAboveAndBelow() {
        // 容器 1000×1000，图片 2000×1000：按下宽度铺满，缩放比 0.5
        val bounds = ImageCropper.displayBounds(1000f, 1000f, 2000, 1000)

        assertEquals(0f, bounds.left, tolerance)
        assertEquals(1000f, bounds.right, tolerance)
        assertEquals(250f, bounds.top, tolerance)
        assertEquals(750f, bounds.bottom, tolerance)
    }

    @Test
    fun tallImageLeavesBlankBarsLeftAndRight() {
        // 容器 1000×1000，图片 1000×2000：上下铺满，左右各留 250
        val bounds = ImageCropper.displayBounds(1000f, 1000f, 1000, 2000)

        assertEquals(250f, bounds.left, tolerance)
        assertEquals(750f, bounds.right, tolerance)
        assertEquals(0f, bounds.top, tolerance)
        assertEquals(1000f, bounds.bottom, tolerance)
    }

    @Test
    fun degenerateInputYieldsEmptyBoundsInsteadOfCrashing() {
        assertEquals(0f, ImageCropper.displayBounds(0f, 100f, 100, 100).width, tolerance)
        assertEquals(0f, ImageCropper.displayBounds(100f, 100f, 0, 100).width, tolerance)
    }

    // ---------------------------------------------------------- toImageRect

    @Test
    fun frameCoveringWholeDisplayYieldsWholeImage() {
        // 图片与容器同尺寸，缩放比 1，无偏移
        val rect = ImageCropper.toImageRect(
            frame = ImageCropper.CropFrame(0f, 0f, 1000f, 1000f),
            viewWidth = 1000f,
            viewHeight = 1000f,
            imageWidth = 1000,
            imageHeight = 1000
        )

        assertNotNull(rect)
        assertEquals(0, rect!!.left)
        assertEquals(0, rect.top)
        assertEquals(1000, rect.right)
        assertEquals(1000, rect.bottom)
    }

    @Test
    fun centerFrameMapsToImageCenter() {
        val rect = ImageCropper.toImageRect(
            frame = ImageCropper.CropFrame(250f, 250f, 750f, 750f),
            viewWidth = 1000f,
            viewHeight = 1000f,
            imageWidth = 1000,
            imageHeight = 1000
        )

        assertEquals(250, rect!!.left)
        assertEquals(250, rect.top)
        assertEquals(750, rect.right)
        assertEquals(750, rect.bottom)
    }

    @Test
    fun letterboxOffsetIsSubtractedInTheScaledAxis() {
        // 2000×1000 的图在 1000×1000 容器里，顶部留白 250、缩放 0.5。
        // 若忘记扣掉这 250，裁出来的位置会整体偏上。
        val rect = ImageCropper.toImageRect(
            frame = ImageCropper.CropFrame(0f, 250f, 1000f, 750f),
            viewWidth = 1000f,
            viewHeight = 1000f,
            imageWidth = 2000,
            imageHeight = 1000
        )

        assertEquals(0, rect!!.left)
        assertEquals(0, rect.top)
        assertEquals(2000, rect.right)
        assertEquals(1000, rect.bottom)
    }

    @Test
    fun frameBeyondImageIsClampedIntoRange() {
        // 手指可能拖到留白区，坐标换算后必须被夹回图片内
        val rect = ImageCropper.toImageRect(
            frame = ImageCropper.CropFrame(-500f, -500f, 5000f, 5000f),
            viewWidth = 1000f,
            viewHeight = 1000f,
            imageWidth = 800,
            imageHeight = 600
        )

        assertEquals(0, rect!!.left)
        assertEquals(0, rect.top)
        assertEquals(800, rect.right)
        assertEquals(600, rect.bottom)
    }

    @Test
    fun emptyImageSizeYieldsNull() {
        assertNull(
            ImageCropper.toImageRect(
                ImageCropper.CropFrame(0f, 0f, 10f, 10f), 100f, 100f, 0, 0
            )
        )
    }

    // ---------------------------------------------------------- sanitize

    @Test
    fun sanitizeForcesAtLeastOnePixel() {
        val rect = ImageCropper.sanitize(
            ImageCropper.CropRect(100, 100, 100, 100), 500, 500
        )

        assertEquals(1, rect!!.width)
        assertEquals(1, rect.height)
    }

    @Test
    fun sanitizeRejectsEmptyImage() {
        assertNull(ImageCropper.sanitize(ImageCropper.CropRect(0, 0, 10, 10), 0, 100))
    }

    // ---------------------------------------------------------- clampFrame

    private val bounds = ImageCropper.CropFrame(0f, 250f, 1000f, 750f)

    @Test
    fun oversizedFrameIsShrunkToBounds() {
        val result = ImageCropper.clampFrame(
            ImageCropper.CropFrame(-100f, 0f, 2000f, 2000f), bounds, 50f
        )

        assertEquals(bounds.left, result.left, tolerance)
        assertEquals(bounds.top, result.top, tolerance)
        assertEquals(bounds.right, result.right, tolerance)
        assertEquals(bounds.bottom, result.bottom, tolerance)
    }

    @Test
    fun tinyFrameIsGrownToMinimumSize() {
        val result = ImageCropper.clampFrame(
            ImageCropper.CropFrame(100f, 300f, 105f, 305f), bounds, 64f
        )

        assertTrue("宽度应被抬到最小边长", result.width >= 64f - tolerance)
        assertTrue("高度应被抬到最小边长", result.height >= 64f - tolerance)
    }

    @Test
    fun minimumSizeLargerThanBoundsDoesNotEscape() {
        // 容器很小时，最小边长不能把框顶出边界
        val tiny = ImageCropper.CropFrame(0f, 0f, 30f, 20f)
        val result = ImageCropper.clampFrame(
            ImageCropper.CropFrame(0f, 0f, 5f, 5f), tiny, 500f
        )

        assertTrue(result.left >= tiny.left - tolerance)
        assertTrue(result.top >= tiny.top - tolerance)
        assertTrue(result.right <= tiny.right + tolerance)
        assertTrue(result.bottom <= tiny.bottom + tolerance)
    }

    // ---------------------------------------------------------- applyDrag

    @Test
    fun draggingInsideMovesWholeFrame() {
        val start = ImageCropper.CropFrame(100f, 300f, 400f, 600f)
        val moved = ImageCropper.applyDrag(
            start, ImageCropper.Handle.INSIDE, 50f, 20f, bounds, 50f
        )

        assertEquals(150f, moved.left, tolerance)
        assertEquals(320f, moved.top, tolerance)
        assertEquals(450f, moved.right, tolerance)
        assertEquals(620f, moved.bottom, tolerance)
    }

    @Test
    fun draggingInsideAgainstEdgeStopsWithoutShrinking() {
        // 整体移动撞到边界时必须"停住"，而不是被压扁
        val start = ImageCropper.CropFrame(100f, 300f, 400f, 600f)
        val moved = ImageCropper.applyDrag(
            start, ImageCropper.Handle.INSIDE, -5000f, 0f, bounds, 50f
        )

        assertEquals(bounds.left, moved.left, tolerance)
        assertEquals(start.width, moved.width, tolerance)
    }

    @Test
    fun draggingCornerResizesOnlyThatCorner() {
        val start = ImageCropper.CropFrame(200f, 300f, 600f, 600f)
        val resized = ImageCropper.applyDrag(
            start, ImageCropper.Handle.TOP_LEFT, 50f, 30f, bounds, 50f
        )

        assertEquals(250f, resized.left, tolerance)
        assertEquals(330f, resized.top, tolerance)
        // 另外两边不应被动到
        assertEquals(600f, resized.right, tolerance)
        assertEquals(600f, resized.bottom, tolerance)
    }

    @Test
    fun draggingPastOppositeEdgeIsStoppedByMinimumSize() {
        // 把左边一路拖过右边，框应停在最小边长而不是翻转
        val start = ImageCropper.CropFrame(200f, 300f, 600f, 600f)
        val resized = ImageCropper.applyDrag(
            start, ImageCropper.Handle.LEFT, 5000f, 0f, bounds, 80f
        )

        assertTrue("宽度不应小于最小边长", resized.width >= 80f - tolerance)
        assertTrue("左右不应翻转", resized.right > resized.left)
    }

    // ---------------------------------------------------------- hitTest

    @Test
    fun hitTestFindsCornersEdgesAndInside() {
        val box = ImageCropper.CropFrame(100f, 100f, 400f, 400f)

        assertEquals(
            ImageCropper.Handle.TOP_LEFT,
            ImageCropper.hitTest(102f, 103f, box, 20f)
        )
        assertEquals(
            ImageCropper.Handle.BOTTOM_RIGHT,
            ImageCropper.hitTest(398f, 399f, box, 20f)
        )
        assertEquals(
            ImageCropper.Handle.INSIDE,
            ImageCropper.hitTest(250f, 250f, box, 20f)
        )
        assertEquals(
            ImageCropper.Handle.NONE,
            ImageCropper.hitTest(10f, 10f, box, 20f)
        )
    }

    @Test
    fun hitTestPrefersCornerOverEdge() {
        // 角落同时贴近两条边时，应判为角而不是边，否则斜向拖动会变成单轴
        val box = ImageCropper.CropFrame(100f, 100f, 400f, 400f)

        assertEquals(
            ImageCropper.Handle.TOP_LEFT,
            ImageCropper.hitTest(100f, 105f, box, 20f)
        )
    }
}
