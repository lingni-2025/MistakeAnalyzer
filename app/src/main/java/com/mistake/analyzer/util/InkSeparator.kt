package com.mistake.analyzer.util

/**
 * 把「印刷题目」和「学生手写笔迹」按颜色分开。
 *
 * 之所以按颜色做：试卷印刷体几乎都是黑色，而学生作答、订正普遍用蓝笔或红笔，
 * 这是离线条件下唯一稳定可信的区分线索。相对的，用「置信度偏低」「字串歪斜」
 * 之类的启发式去猜手写体并不可靠，会把正常题目误删，所以这里不做那种猜测。
 *
 * 明确的能力边界：
 * - 蓝笔、红笔、绿笔等彩色笔迹：可以分离。
 * - **黑笔、铅笔**作答：与印刷体在颜色上无法区分，[separate] 会返回未生效，
 *   由界面如实告知用户，而不是硬删一通。
 *
 * 算法在 ARGB 像素数组上原地修改（把被判为笔迹的像素涂白），不依赖 Android，
 * 因此可以在 JVM 上直接测。
 */
object InkSeparator {

    /** 一个像素的色度（max-min），低于该值视为中性色（黑、灰、白）。 */
    private const val NEUTRAL_CHROMA = 40

    /** 色度达到该值才算「明显带色」，用来避免把偏黄纸张、阴影当成彩笔。 */
    private const val STRONG_CHROMA = 60

    /**
     * 彩色墨迹的亮度上限。
     *
     * 蓝笔往往比印刷体浅，只用 Otsu 的暗部阈值会把它们漏掉；
     * 但也不能放到全白，否则整张纸都被判成墨迹。210 是留出的折中线。
     */
    private const val COLORED_INK_MAX_LUMINANCE = 210

    /** 彩色笔迹占全部墨迹的比例达到该值才认为「页面上存在笔迹」。 */
    private const val COLORED_SHARE_THRESHOLD = 0.02

    /** 中性墨迹（印刷体）至少要占这么多，否则说明整页都是彩笔，谈不上分离。 */
    private const val NEUTRAL_SHARE_MIN = 0.15

    private const val WHITE = 0xFFFFFFFF.toInt()

    /**
     * 处理结果，用于向用户如实说明发生了什么。
     */
    data class Result(
        /** 是否真的做了分离（false 时 pixels 未被修改）。 */
        val applied: Boolean,
        /** 墨迹像素总数。 */
        val inkPixels: Int,
        /** 被判为彩色笔迹的像素数。 */
        val coloredPixels: Int,
        /** 实际涂白（含抗锯齿边缘）的像素数。 */
        val removedPixels: Int,
        /** 给用户看的一句话说明。 */
        val note: String
    )

    /**
     * 原地处理 [pixels]（ARGB_8888，行优先）。
     *
     * @return 处理结果；[Result.applied] 为 false 表示没有可用的颜色线索。
     */
    fun separate(pixels: IntArray, width: Int, height: Int): Result {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return Result(false, 0, 0, 0, "图片尺寸无效，未做笔迹分离")
        }

        val total = width * height
        val luminance = IntArray(total)
        val chroma = IntArray(total)
        for (i in 0 until total) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            luminance[i] = (r * 299 + g * 587 + b * 114) / 1000
            chroma[i] = maxOf(r, g, b) - minOf(r, g, b)
        }

        val threshold = otsuThreshold(luminance)
        if (threshold <= 0) {
            return Result(false, 0, 0, 0, "整页几乎没有墨迹，未做笔迹分离")
        }

        val isInk = BooleanArray(total)
        var inkPixels = 0
        for (i in 0 until total) {
            val dark = luminance[i] <= threshold
            // 彩色墨迹即便比印刷体浅也仍然是墨迹；只看暗部阈值会把蓝笔漏掉
            val chromatic = chroma[i] >= STRONG_CHROMA &&
                luminance[i] <= COLORED_INK_MAX_LUMINANCE
            if (dark || chromatic) {
                isInk[i] = true
                inkPixels++
            }
        }
        if (inkPixels == 0) {
            return Result(false, 0, 0, 0, "整页几乎没有墨迹，未做笔迹分离")
        }

        val isColored = BooleanArray(total)
        var coloredPixels = 0
        for (i in 0 until total) {
            if (!isInk[i]) continue
            if (chroma[i] >= NEUTRAL_CHROMA) {
                isColored[i] = true
                coloredPixels++
            }
        }

        val coloredShare = coloredPixels.toDouble() / inkPixels
        val neutralShare = 1.0 - coloredShare

        // 只有「彩色笔迹确实存在」且「仍有足够黑色印刷体」时，分离才有意义。
        // 整页都是蓝笔时把它全涂白等于毁了这张图。
        if (coloredShare < COLORED_SHARE_THRESHOLD) {
            return Result(
                applied = false,
                inkPixels = inkPixels,
                coloredPixels = coloredPixels,
                removedPixels = 0,
                note = "未检测到彩色笔迹，黑笔或铅笔无法与印刷体区分"
            )
        }
        if (neutralShare < NEUTRAL_SHARE_MIN) {
            return Result(
                applied = false,
                inkPixels = inkPixels,
                coloredPixels = coloredPixels,
                removedPixels = 0,
                note = "整页以彩色笔迹为主，未做分离以免把题目一并去掉"
            )
        }

        var removed = 0
        for (i in 0 until total) {
            if (isColored[i]) {
                pixels[i] = WHITE
                removed++
            }
        }

        // 抗锯齿会在笔迹边缘留下颜色很淡的过渡像素，紧贴笔迹把它们一并涂白，
        // 否则残留的浅色边缘仍会被识别成文字。只吃「本身也带一点颜色」的邻居，
        // 避免把紧邻的黑色印刷体吃掉。
        val fringe = NEUTRAL_CHROMA / 2
        for (y in 0 until height) {
            for (x in 0 until width) {
                val i = y * width + x
                if (isColored[i]) continue
                if (!hasColoredNeighbor(isColored, width, height, x, y)) continue
                if (chroma[i] >= fringe) {
                    pixels[i] = WHITE
                    removed++
                }
            }
        }

        return Result(
            applied = true,
            inkPixels = inkPixels,
            coloredPixels = coloredPixels,
            removedPixels = removed,
            note = "已按颜色去掉 $coloredPixels 个彩色笔迹像素"
        )
    }

    private fun hasColoredNeighbor(
        isColored: BooleanArray,
        width: Int,
        height: Int,
        x: Int,
        y: Int
    ): Boolean {
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = x + dx
                val ny = y + dy
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
                if (isColored[ny * width + nx]) return true
            }
        }
        return false
    }

    /**
     * Otsu 阈值：按类间方差最大来自动划一条「墨迹 / 纸张」的界线。
     *
     * 固定阈值在逆光、阴影、泛黄纸张上都会失灵，考试卷拍照恰恰全是这些情况。
     */
    internal fun otsuThreshold(luminance: IntArray): Int {
        val histogram = IntArray(256)
        for (value in luminance) {
            histogram[value.coerceIn(0, 255)]++
        }
        val total = luminance.size
        if (total == 0) return 0

        var sum = 0L
        for (i in 0 until 256) sum += i.toLong() * histogram[i]

        var sumBackground = 0L
        var weightBackground = 0
        var bestVariance = -1.0
        var bestThreshold = 0

        for (t in 0 until 256) {
            weightBackground += histogram[t]
            if (weightBackground == 0) continue
            val weightForeground = total - weightBackground
            if (weightForeground == 0) break

            sumBackground += t.toLong() * histogram[t]
            val meanBackground = sumBackground.toDouble() / weightBackground
            val meanForeground = (sum - sumBackground).toDouble() / weightForeground
            val diff = meanBackground - meanForeground
            val variance = weightBackground.toDouble() * weightForeground * diff * diff

            if (variance > bestVariance) {
                bestVariance = variance
                bestThreshold = t
            }
        }
        return bestThreshold
    }
}
