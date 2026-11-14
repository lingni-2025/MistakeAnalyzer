package com.mistake.analyzer.util

import kotlin.math.max
import kotlin.math.min

/**
 * 从题目照片里找出「插图」区域（几何图、函数图像、电路图等）。
 *
 * 思路只有一条，但很可靠：**已知文字在哪，就把文字挖掉，剩下的墨迹团块就是图**。
 * 文字的包围盒来自 OCR（ML Kit 的每一行都给 boundingBox），所以这里不猜字形，
 * 只做像素层面的连通域分析。相比"按颜色/按形状猜"，这条路径离线、确定性强。
 *
 * 这样做不到的事情也要说清楚：如果插图与文字紧密结合成一体（例如图上有大量
 * 标注文字连成一片），挖掉文字后图也被挖掉了，就会抽不出来。这时宁可返回
 * 「没找到」并说明原因，也不要裁一张空白图存进错题本。
 *
 * 纯计算，不依赖 Android 类型，可在 JVM 上直接测。
 */
object FigureExtractor {

    /** 矩形，像素坐标（右下开区间）。 */
    data class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val area: Long get() = width.toLong() * height.toLong()

        fun padded(px: Int, imageWidth: Int, imageHeight: Int): Rect = Rect(
            left = max(0, left - px),
            top = max(0, top - px),
            right = min(imageWidth, right + px),
            bottom = min(imageHeight, bottom + px)
        )

        fun intersects(other: Rect, gap: Int): Boolean =
            left - gap < other.right &&
                right + gap > other.left &&
                top - gap < other.bottom &&
                bottom + gap > other.top

        fun union(other: Rect): Rect = Rect(
            left = min(left, other.left),
            top = min(top, other.top),
            right = max(right, other.right),
            bottom = max(bottom, other.bottom)
        )
    }

    data class Result(
        /** 抽出的插图区域，按墨迹量从多到少排。 */
        val figures: List<Rect>,
        val inkPixels: Int,
        /** 落在文字框里、被挖掉的墨迹像素数。 */
        val textPixels: Int,
        /** 给用户看的一句话说明。 */
        val note: String
    )

    /** 文字包围盒外扩几个像素，用来把字的上伸/下伸部分一起挖掉。 */
    private const val TEXT_MASK_PAD = 8

    /** 一个连通域至少要有这么多墨迹像素，才可能是一幅图而不是噪点。 */
    private const val MIN_INK_PIXELS = 150

    /** 连通域包围盒的最小边，太小多半是标点残留。 */
    private const val MIN_BOX_SIDE = 18

    /**
     * 短边至少要占页面短边的这个比例。
     *
     * 只靠绝对像素拦不住"一条竖线"——它在图上很长，但宽只有几十像素，
     * 抽出来就是一条毫无用处的窄条。用相对比例才和页面尺寸无关。
     */
    private const val MIN_SIDE_RATIO = 0.06

    /** 长宽比超过该值的块基本是细长条（装订线残影、被切断的边框），不是插图。 */
    private const val MAX_ASPECT = 8f

    /** 裁剪框里的墨迹密度低于该值时视为空白区域，不是插图。 */
    private const val MIN_INK_DENSITY = 0.012f

    /** 墨迹在行方向、列方向上各自至少覆盖该比例的跨度，否则视为"挤在一角"。 */
    private const val MIN_AXIS_COVERAGE = 0.3f

    /** 细分隔线（页眉横线、表格线）的特征：一边极薄、另一边很长。 */
    private const val RULE_MAX_THICKNESS = 5
    private const val RULE_MIN_LENGTH = 120

    /** 图形的各个笔画常常是分离的连通域，距离小于该值就合并成同一幅图。 */
    private const val MERGE_GAP = 24

    /** 裁图时四周留一点白边，避免把图的边界切掉。 */
    private const val FIGURE_PAD = 10

    /**
     * 顶点标注（A、B、C、D、O 这类）通常在图形外一点点，
     * 只按墨迹算包围盒会把它们切掉，图就看不明白了。
     *
     * 距离放到 45 像素：真实试卷上「DNA」「RNA」这类标注离线条能有几十像素，
     * 30 的时候就被切在图外了。宁可放宽一点，也不要交出一张没有标注的图 ——
     * 一段完整题干要宽得多（通常 200 像素以上），仍然被下面的宽度上限挡在外面。
     */
    private const val LABEL_GAP = 45

    /** 只有"小"文字块才算标注：一段题干显然比这个宽。 */
    private const val LABEL_MAX_WIDTH = 110
    private const val LABEL_MAX_HEIGHT = 70

    /**
     * 整行落在图内时，超过这个字数就不当"图内文字"处理。
     *
     * 真实试卷里插图往往紧挨着题干，扩展后的图框会盖住旁边一整行提问；
     * 如果只按"中心在图内"就删，会把真正的题目吃掉 —— 这比留下一个标注更糟。
     */
    private const val MAX_INLINE_LABEL_LENGTH = 8

    /**
     * @param textRects OCR 给出的文字包围盒（与 [pixels] 同一坐标系）。
     * @param maxFigures 最多返回几幅图，避免一张卷子抽出十几块碎片。
     */
    fun extract(
        pixels: IntArray,
        width: Int,
        height: Int,
        textRects: List<Rect>,
        maxFigures: Int = 4
    ): Result {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return Result(emptyList(), 0, 0, "图片尺寸无效，未做插图提取")
        }

        val total = width * height
        val luminance = IntArray(total)
        for (i in 0 until total) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            luminance[i] = (r * 299 + g * 587 + b * 114) / 1000
        }

        val threshold = InkSeparator.otsuThreshold(luminance)
        if (threshold <= 0) {
            return Result(emptyList(), 0, 0, "整页几乎是空白，没有可提取的插图")
        }

        // 1) 墨迹掩码
        val ink = BooleanArray(total)
        var inkPixels = 0
        for (i in 0 until total) {
            if (luminance[i] <= threshold) {
                ink[i] = true
                inkPixels++
            }
        }
        if (inkPixels == 0) {
            return Result(emptyList(), 0, 0, "整页几乎是空白，没有可提取的插图")
        }

        // 2) 挖掉文字区域
        var textPixels = 0
        textRects.forEach { rect ->
            val box = rect.padded(TEXT_MASK_PAD, width, height)
            for (y in box.top until box.bottom) {
                val rowStart = y * width
                for (x in box.left until box.right) {
                    val index = rowStart + x
                    if (ink[index]) {
                        ink[index] = false
                        textPixels++
                    }
                }
            }
        }

        if (textPixels == 0 && inkPixels > 0) {
            // 没有任何文字框信息。这时候"剩下的墨迹"包含全部文字，
            // 抽出来的会是整页文字块，不如直接说做不到。
            return Result(
                figures = emptyList(),
                inkPixels = inkPixels,
                textPixels = 0,
                note = "没有识别到文字位置，无法区分插图与文字"
            )
        }

        // 3) 连通域
        val visited = BooleanArray(total)
        val stack = IntArray(total)
        val components = mutableListOf<Rect>()
        val componentInk = mutableListOf<Int>()

        for (start in 0 until total) {
            if (!ink[start] || visited[start]) continue

            var top = 0
            stack[top++] = start
            visited[start] = true

            var minX = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var minY = Int.MAX_VALUE
            var maxY = Int.MIN_VALUE
            var count = 0

            while (top > 0) {
                val index = stack[--top]
                count++
                val x = index % width
                val y = index / width
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                // 四邻域就够了：八邻域会把相邻但不相连的笔画过早并到一起
                if (x > 0) {
                    val n = index - 1
                    if (ink[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (x < width - 1) {
                    val n = index + 1
                    if (ink[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (y > 0) {
                    val n = index - width
                    if (ink[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (y < height - 1) {
                    val n = index + width
                    if (ink[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
            }

            val box = Rect(minX, minY, maxX + 1, maxY + 1)
            if (isLikelyRule(box)) continue
            if (isUnusableShape(box, width, height)) continue
            if (count < MIN_INK_PIXELS) continue
            if (box.width < MIN_BOX_SIDE && box.height < MIN_BOX_SIDE) continue

            components += box
            componentInk += count
        }

        if (components.isEmpty()) {
            return Result(
                figures = emptyList(),
                inkPixels = inkPixels,
                textPixels = textPixels,
                note = "没有找到成块的插图（可能这道题的图很小，或整页都是文字）"
            )
        }

        // 4) 合并彼此靠近的连通域：一幅图的线条往往分成多个连通域
        val merged = mutableListOf<Rect>()
        val mergedInk = mutableListOf<Int>()
        components.forEachIndexed { index, box ->
            var current = box
            var currentInk = componentInk[index]
            var changed = true
            while (changed) {
                changed = false
                var i = 0
                while (i < merged.size) {
                    if (merged[i].intersects(current, MERGE_GAP)) {
                        current = merged[i].union(current)
                        currentInk += mergedInk[i]
                        merged.removeAt(i)
                        mergedInk.removeAt(i)
                        changed = true
                    } else {
                        i++
                    }
                }
            }
            merged += current
            mergedInk += currentInk
        }

        // 5) 合并后再过滤一次：合并出来的大块也可能只是几条分隔线拼在一起
        val candidates = merged.indices
            .filter {
                mergedInk[it] >= MIN_INK_PIXELS &&
                    !isLikelyRule(merged[it]) &&
                    !isUnusableShape(merged[it], width, height)
            }
            .map { index ->
                // 末端再用墨迹密度把"几乎空白"的框剔掉：两幅图之间的空白区域
                // 会被标注扩张撑成一个大框，但里面几乎没有墨迹
                index to expandToLabels(merged[index], textRects)
                    .padded(FIGURE_PAD, width, height)
            }
            .filter { (index, rect) ->
                inkDensity(mergedInk[index], rect) >= MIN_INK_DENSITY &&
                    hasDistributedInk(ink, width, rect)
            }
            .sortedByDescending { (index, _) -> mergedInk[index] }
            .take(maxFigures)
            .map { (_, rect) -> rect }

        if (candidates.isEmpty()) {
            return Result(
                figures = emptyList(),
                inkPixels = inkPixels,
                textPixels = textPixels,
                note = "找到的墨迹块都太小，未提取插图"
            )
        }

        return Result(
            figures = candidates,
            inkPixels = inkPixels,
            textPixels = textPixels,
            note = "提取到 ${candidates.size} 处插图"
        )
    }

    /** 极薄且极长的块基本是表格线、页眉横线，不是图。 */
    private fun isLikelyRule(box: Rect): Boolean {
        val thinHorizontal = box.height <= RULE_MAX_THICKNESS && box.width >= RULE_MIN_LENGTH
        val thinVertical = box.width <= RULE_MAX_THICKNESS && box.height >= RULE_MIN_LENGTH
        return thinHorizontal || thinVertical
    }

    /**
     * 形状本身就不像一幅图：太窄的细长条、或者短边远小于页面的碎片。
     *
     * 这类块的真身往往是装订线残影、被裁断的边框、或者一条答题横线，
     * 抽出来只会占掉插图名额，让真正的图被挤掉。
     */
    private fun isUnusableShape(box: Rect, imageWidth: Int, imageHeight: Int): Boolean {
        val w = box.width
        val h = box.height
        if (w <= 0 || h <= 0) return true

        val minSide = minOf(w, h)
        val longSide = maxOf(w, h)
        if (longSide.toFloat() / minSide.toFloat() > MAX_ASPECT) return true

        val requiredSide = maxOf(
            MIN_BOX_SIDE,
            (minOf(imageWidth, imageHeight) * MIN_SIDE_RATIO).toInt()
        )
        return minSide < requiredSide
    }

    /**
     * 判断一行文字是不是"图里的内容"（顶点标注、图内数值等），而不是题干。
     *
     * 这是把插图从照片里抠出来之后的必要一步：图上的 A、B、C、D 同样是印刷体，
     * OCR 会老实读出来，如果不剔除，题干末尾就会多出几行孤零零的字母。
     *
     * 两条判据：
     * 1. 文字行基本落在某幅图的范围内 —— 那它就是图的一部分；
     * 2. 很短（1~2 个字）且紧贴某幅图 —— 顶点标注常在图形外侧一点点，
     *    这类只有单字母，不会误伤正常题干；而像「A. 选项内容」这种
     *    选择题选项因为有长度，不会被判成标注。
     */
    fun isFigureLabel(text: String, box: Rect, figures: List<Rect>): Boolean {
        if (figures.isEmpty()) return false
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false

        // 判据 0：几乎整行都落在图里 —— 确定是图内文字（坐标轴标注、图例等）
        if (figures.any { coverage(box, it) >= 0.8f }) return true

        // 判据 1：短标注落在图内（顶点名、图内数值）
        val centerInside = figures.any { figure ->
            val cx = (box.left + box.right) / 2
            val cy = (box.top + box.bottom) / 2
            cx >= figure.left && cx <= figure.right && cy >= figure.top && cy <= figure.bottom
        }
        if (centerInside && trimmed.length <= MAX_INLINE_LABEL_LENGTH) return true

        // 判据 2：极短且贴着图（顶点标注常在图形外侧一点点）
        if (trimmed.length <= 2) {
            return figures.any { it.intersects(box, LABEL_GAP) }
        }
        return false
    }

    /** [inner] 有多大比例落在 [outer] 里。 */
    private fun coverage(inner: Rect, outer: Rect): Float {
        val left = max(inner.left, outer.left)
        val top = max(inner.top, outer.top)
        val right = min(inner.right, outer.right)
        val bottom = min(inner.bottom, outer.bottom)
        if (right <= left || bottom <= top) return 0f
        val overlap = (right - left).toLong() * (bottom - top).toLong()
        val area = inner.area
        if (area <= 0L) return 0f
        return overlap.toFloat() / area.toFloat()
    }

    /**
     * 把紧贴图形的小文字块（顶点标注）并入裁剪范围。
     *
     * 只吃"小"文字：如果对一段完整题干也做这种扩张，图旁边就会拖进半行字。
     * 反复并到不再变化为止 —— 标注有时连着好几个（A、B、C 依次挨着）。
     */
    private fun expandToLabels(figure: Rect, textRects: List<Rect>): Rect {
        var result = figure
        var changed = true
        while (changed) {
            changed = false
            for (label in textRects) {
                if (label.width > LABEL_MAX_WIDTH || label.height > LABEL_MAX_HEIGHT) continue
                if (!result.intersects(label, LABEL_GAP)) continue
                if (result.covers(label)) continue
                result = result.union(label)
                changed = true
            }
        }
        return result
    }

    private fun Rect.covers(other: Rect): Boolean =
        left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

    /** 墨迹像素占裁剪框面积的比例。空白区域这个值会非常低。 */
    private fun inkDensity(inkPixels: Int, rect: Rect): Float {
        val area = rect.area
        if (area <= 0L) return 0f
        return inkPixels.toFloat() / area.toFloat()
    }

    /**
     * 墨迹是否在两个方向上都铺开了。
     *
     * 这条专门用来剔掉"两幅图之间的空白缝隙"：那种框是标注链式扩张撑出来的，
     * 墨迹只挤在一角，行方向几乎不覆盖；而真正的插图（哪怕只是空心线框）
     * 行、列两个方向都会铺开。
     *
     * 不能用"中心必须有墨迹"来代替：空心的矩形、三角形的中心本来就是空的。
     */
    private fun hasDistributedInk(ink: BooleanArray, width: Int, rect: Rect): Boolean {
        if (rect.width <= 0 || rect.height <= 0) return false

        val colsWithInk = BooleanArray(rect.width)
        var rowsWithInk = 0
        for (y in rect.top until rect.bottom) {
            val rowStart = y * width
            var rowHasInk = false
            for (x in rect.left until rect.right) {
                if (ink[rowStart + x]) {
                    rowHasInk = true
                    colsWithInk[x - rect.left] = true
                }
            }
            if (rowHasInk) rowsWithInk++
        }

        val rowCoverage = rowsWithInk.toFloat() / rect.height
        val colCoverage = colsWithInk.count { it }.toFloat() / rect.width
        return rowCoverage >= MIN_AXIS_COVERAGE && colCoverage >= MIN_AXIS_COVERAGE
    }
}
