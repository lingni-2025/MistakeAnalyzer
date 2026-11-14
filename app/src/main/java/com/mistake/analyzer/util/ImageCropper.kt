package com.mistake.analyzer.util

import kotlin.math.roundToInt

/**
 * 裁剪框的坐标换算。
 *
 * 界面上的裁剪框用的是「显示坐标」——图片按 Fit 居中缩放后占用的那块区域的坐标；
 * 而真正裁剪需要的是「原图坐标」。两者之间隔着一次缩放和一次居中偏移。
 *
 * 这部分刻意做成纯计算、不碰 Android 类型，才能在 JVM 上直接测：
 * 坐标算错会裁出偏移的图，而这类错误在真机上很难一眼看出来。
 */
object ImageCropper {

    /** 裁剪框，显示坐标。 */
    data class CropFrame(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    /** 裁剪区域，原图像素坐标。 */
    data class CropRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /**
     * 图片按 ContentScale.Fit 显示时在容器里占用的矩形。
     *
     * Fit 取较小的缩放比例，所以长宽比不匹配时会在另一轴上留出居中空白。
     * 这块空白必须在换算时扣掉，否则裁出来的位置会整体偏移。
     */
    fun displayBounds(
        viewWidth: Float,
        viewHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): CropFrame {
        if (viewWidth <= 0f || viewHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
            return CropFrame(0f, 0f, 0f, 0f)
        }
        val scale = minOf(viewWidth / imageWidth, viewHeight / imageHeight)
        val width = imageWidth * scale
        val height = imageHeight * scale
        val left = (viewWidth - width) / 2f
        val top = (viewHeight - height) / 2f
        return CropFrame(left, top, left + width, top + height)
    }

    /** 把显示坐标的裁剪框换算成原图坐标。 */
    fun toImageRect(
        frame: CropFrame,
        viewWidth: Float,
        viewHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): CropRect? {
        if (imageWidth <= 0 || imageHeight <= 0) return null
        val display = displayBounds(viewWidth, viewHeight, imageWidth, imageHeight)
        val scale = if (display.width > 0f) display.width / imageWidth else 0f
        if (scale <= 0f) return null

        return sanitize(
            CropRect(
                left = ((frame.left - display.left) / scale).roundToInt(),
                top = ((frame.top - display.top) / scale).roundToInt(),
                right = ((frame.right - display.left) / scale).roundToInt(),
                bottom = ((frame.bottom - display.top) / scale).roundToInt()
            ),
            imageWidth,
            imageHeight
        )
    }

    /**
     * 把裁剪区域夹进图片范围，并保证至少 1 像素宽高。
     *
     * Bitmap.createBitmap 对越界或零尺寸会直接抛 IllegalArgumentException，
     * 所以这份校验不能省——手指滑到框外是很容易发生的。
     */
    fun sanitize(rect: CropRect, imageWidth: Int, imageHeight: Int): CropRect? {
        if (imageWidth <= 0 || imageHeight <= 0) return null

        val left = rect.left.coerceIn(0, imageWidth - 1)
        val top = rect.top.coerceIn(0, imageHeight - 1)
        val right = rect.right.coerceIn(left + 1, imageWidth)
        val bottom = rect.bottom.coerceIn(top + 1, imageHeight)
        return CropRect(left, top, right, bottom)
    }

    /**
     * 把手势位移作用到裁剪框上。
     *
     * 内部拖动是整体平移并夹在边界内；把手拖动只动对应的边或角，
     * 最后统一交给 [clampFrame] 收口。
     */
    fun applyDrag(
        frame: CropFrame,
        handle: Handle,
        dragX: Float,
        dragY: Float,
        bounds: CropFrame,
        minSize: Float
    ): CropFrame {
        var left = frame.left
        var top = frame.top
        var right = frame.right
        var bottom = frame.bottom

        when (handle) {
            Handle.INSIDE -> {
                // 整体移动时先算能被允许的位移量，避免贴边后被压扁
                val dx = dragX.coerceIn(bounds.left - left, bounds.right - right)
                val dy = dragY.coerceIn(bounds.top - top, bounds.bottom - bottom)
                left += dx
                right += dx
                top += dy
                bottom += dy
            }

            Handle.TOP_LEFT -> { left += dragX; top += dragY }
            Handle.TOP_RIGHT -> { right += dragX; top += dragY }
            Handle.BOTTOM_LEFT -> { left += dragX; bottom += dragY }
            Handle.BOTTOM_RIGHT -> { right += dragX; bottom += dragY }
            Handle.LEFT -> left += dragX
            Handle.RIGHT -> right += dragX
            Handle.TOP -> top += dragY
            Handle.BOTTOM -> bottom += dragY
            Handle.NONE -> Unit
        }

        return clampFrame(CropFrame(left, top, right, bottom), bounds, minSize)
    }

    /** 把裁剪框限制在图片显示区域内，并保证不小于最小边长。 */
    fun clampFrame(frame: CropFrame, bounds: CropFrame, minSize: Float): CropFrame {
        if (bounds.width <= 0f || bounds.height <= 0f) return bounds

        val lower = minSize.coerceAtMost(minOf(bounds.width, bounds.height)).coerceAtLeast(1f)

        val left = frame.left.coerceIn(bounds.left, bounds.right - lower)
        val top = frame.top.coerceIn(bounds.top, bounds.bottom - lower)
        val right = frame.right.coerceIn(left + lower, bounds.right)
        val bottom = frame.bottom.coerceIn(top + lower, bounds.bottom)

        return CropFrame(left, top, right, bottom)
    }

    /** 按下位置落在哪个把手或区域内。 */
    fun hitTest(x: Float, y: Float, frame: CropFrame, radius: Float): Handle {
        val nearLeft = kotlin.math.abs(x - frame.left) <= radius
        val nearRight = kotlin.math.abs(x - frame.right) <= radius
        val nearTop = kotlin.math.abs(y - frame.top) <= radius
        val nearBottom = kotlin.math.abs(y - frame.bottom) <= radius

        return when {
            nearLeft && nearTop -> Handle.TOP_LEFT
            nearRight && nearTop -> Handle.TOP_RIGHT
            nearLeft && nearBottom -> Handle.BOTTOM_LEFT
            nearRight && nearBottom -> Handle.BOTTOM_RIGHT
            nearLeft -> Handle.LEFT
            nearRight -> Handle.RIGHT
            nearTop -> Handle.TOP
            nearBottom -> Handle.BOTTOM
            x > frame.left && x < frame.right && y > frame.top && y < frame.bottom -> Handle.INSIDE
            else -> Handle.NONE
        }
    }

    /** 裁剪框上可拖动的部位。 */
    enum class Handle {
        INSIDE, LEFT, RIGHT, TOP, BOTTOM,
        TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT,
        NONE
    }
}
