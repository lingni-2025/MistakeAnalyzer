package com.mistake.analyzer.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 插图区域检测。
 *
 * 这里的用例都是构造出来的像素图：先画"文字块"并把它当作文包围盒传进去，
 * 再在别处画图形，看能不能恰好抽出图形、且不把文字和表格线当成图。
 */
class FigureExtractorTest {

    private val width = 600
    private val height = 400
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF101010.toInt()

    private fun canvas(): IntArray = IntArray(width * height) { white }

    private fun fill(pixels: IntArray, left: Int, top: Int, right: Int, bottom: Int) {
        for (y in top until bottom) {
            for (x in left until right) {
                pixels[y * width + x] = black
            }
        }
    }

    private fun textBlock(pixels: IntArray, top: Int, bottom: Int): FigureExtractor.Rect {
        fill(pixels, 40, top, 540, bottom)
        return FigureExtractor.Rect(40, top, 540, bottom)
    }

    @Test
    fun extractsDiagramOutsideTextAreas() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 120))

        // 一个由三条线段组成的"三角形"，线段之间留了 2px 缝隙
        fill(pixels, 300, 250, 560, 253)   // 底边
        fill(pixels, 302, 253, 305, 300)   // 左边
        fill(pixels, 555, 253, 558, 300)   // 右边

        val result = FigureExtractor.extract(pixels, width, height, text)

        assertEquals(1, result.figures.size)
        val figure = result.figures.first()
        assertTrue("应覆盖三角形左边界，实际 left=${figure.left}", figure.left <= 302)
        assertTrue("应覆盖三角形右边界，实际 right=${figure.right}", figure.right >= 558)
        assertTrue("应覆盖图形上沿，实际 top=${figure.top}", figure.top <= 250)
        assertTrue("应覆盖图形下沿，实际 bottom=${figure.bottom}", figure.bottom >= 300)
        assertTrue(result.note.contains("1"))
    }

    @Test
    fun separatedStrokesOfOneFigureAreMerged() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 100))

        // 三个互不接触、但相距很近的小块，应当合并成一幅图
        fill(pixels, 120, 200, 160, 240)
        fill(pixels, 175, 200, 215, 240)
        fill(pixels, 230, 200, 270, 240)

        val result = FigureExtractor.extract(pixels, width, height, text)

        assertEquals("靠近的笔画应合并为一幅", 1, result.figures.size)
        val figure = result.figures.first()
        assertTrue(figure.left <= 120)
        assertTrue(figure.right >= 270)
    }

    @Test
    fun pageRuleLineIsNotTreatedAsFigure() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 100))
        // 一条横贯整页的细分隔线
        fill(pixels, 20, 180, 580, 183)

        val result = FigureExtractor.extract(pixels, width, height, text)

        assertTrue("表格线/页眉线不应被当成插图", result.figures.isEmpty())
    }

    @Test
    fun textOnlyPageProducesNoFigure() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 120), textBlock(pixels, 160, 240))

        val result = FigureExtractor.extract(pixels, width, height, text)

        assertTrue(result.figures.isEmpty())
        assertTrue(
            "应说明没有找到成块的插图，实际为：${result.note}",
            result.note.contains("没有找到")
        )
    }

    @Test
    fun withoutTextRectsItRefusesInsteadOfGuessing() {
        val pixels = canvas()
        fill(pixels, 100, 100, 400, 300)

        val result = FigureExtractor.extract(pixels, width, height, emptyList())

        assertTrue("没有文字位置就无从区分图文，不应硬抽", result.figures.isEmpty())
        assertTrue(result.note.contains("无法区分"))
    }

    @Test
    fun tinyNoiseSpecksAreIgnored() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 100))
        // 几粒噪点
        fill(pixels, 500, 350, 504, 354)
        fill(pixels, 520, 360, 523, 363)

        val result = FigureExtractor.extract(pixels, width, height, text)

        assertTrue("噪点不该被当成插图", result.figures.isEmpty())
    }

    @Test
    fun figureCountIsCapped() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 20, 60))

        // 三幅互不相干、相距很远的图
        fill(pixels, 40, 200, 120, 280)
        fill(pixels, 250, 200, 330, 280)
        fill(pixels, 460, 200, 540, 280)

        val result = FigureExtractor.extract(pixels, width, height, text, maxFigures = 2)

        assertEquals(2, result.figures.size)
    }

    @Test
    fun invalidSizeIsRejectedWithoutCrash() {
        val result = FigureExtractor.extract(IntArray(4), 100, 100, emptyList())

        assertTrue(result.figures.isEmpty())
        assertTrue(result.note.isNotBlank())
    }

    @Test
    fun paddedRectStaysInsideImage() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 20, 60))
        // 贴着左下角画的图
        fill(pixels, 0, 340, 80, 400)

        val result = FigureExtractor.extract(pixels, width, height, text)

        assertEquals(1, result.figures.size)
        val figure = result.figures.first()
        assertTrue("左边界不能为负", figure.left >= 0)
        assertTrue("下边界不能超过图高", figure.bottom <= height)
    }

    @Test
    fun nearbyVertexLabelIsIncludedInCrop() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 100))
        // 一条折线
        fill(pixels, 300, 250, 560, 253)
        fill(pixels, 300, 253, 303, 300)
        // 顶点标注：很小的一块文字，紧贴图形下方（像 A、B 这种）
        fill(pixels, 300, 306, 318, 330)
        val label = FigureExtractor.Rect(300, 306, 318, 330)

        val result = FigureExtractor.extract(pixels, width, height, text + label)

        assertEquals(1, result.figures.size)
        val bottom = result.figures.first().bottom
        assertTrue("顶点标注应被纳入裁剪范围，实际 bottom=$bottom", bottom >= 330)
    }

    @Test
    fun nearbyParagraphIsNotDraggedIntoTheCrop() {
        val pixels = canvas()
        // 图形上方是一整段题干（很宽），不应该被并进插图
        val paragraph = textBlock(pixels, 40, 120)
        fill(pixels, 300, 250, 560, 253)
        fill(pixels, 300, 253, 303, 300)

        val result = FigureExtractor.extract(pixels, width, height, listOf(paragraph))

        assertEquals(1, result.figures.size)
        val top = result.figures.first().top
        assertTrue("大段题干不该被并入插图，实际 top=$top", top > 200)
    }

    @Test
    fun labelInsideFigureIsRecognisedAsFigureContent() {
        val figure = FigureExtractor.Rect(300, 250, 560, 400)

        assertTrue(
            "落在图内的字母标注不应算题干",
            FigureExtractor.isFigureLabel("D", FigureExtractor.Rect(420, 320, 440, 345), listOf(figure))
        )
        assertTrue(
            "图内的数值文字也算图内容",
            FigureExtractor.isFigureLabel(
                "6cm",
                FigureExtractor.Rect(380, 330, 460, 360),
                listOf(figure)
            )
        )
    }

    @Test
    fun shortLabelJustOutsideFigureIsStillFigureContent() {
        val figure = FigureExtractor.Rect(300, 250, 560, 400)
        // 顶点 A 在图形下方一点
        val label = FigureExtractor.Rect(300, 410, 320, 440)

        assertTrue(
            "紧贴图形的单字母标注应算图内容",
            FigureExtractor.isFigureLabel("A", label, listOf(figure))
        )
    }

    @Test
    fun normalSentenceNearFigureIsKept() {
        val figure = FigureExtractor.Rect(300, 250, 560, 400)
        // 题干就在图上方，两者有交叠但文字很长
        val sentence = FigureExtractor.Rect(60, 200, 600, 235)

        assertFalse(
            "整行题干不能被当成图内文字",
            FigureExtractor.isFigureLabel("求斜边 AB 上的高 CD 的长度。", sentence, listOf(figure))
        )
    }

    @Test
    fun optionLineNearFigureIsNotDropped() {
        val figure = FigureExtractor.Rect(300, 250, 560, 400)
        // 选择题选项：以字母开头但内容长，绝不能因为贴着图就被删
        val option = FigureExtractor.Rect(300, 405, 700, 440)

        assertFalse(
            "选择题选项不是顶点标注",
            FigureExtractor.isFigureLabel("A. 6 厘米", option, listOf(figure))
        )
    }

    @Test
    fun shortLineFarFromFigureIsKept() {
        val figure = FigureExtractor.Rect(300, 250, 560, 400)
        val farLabel = FigureExtractor.Rect(40, 40, 60, 70)

        assertFalse(
            "远离图形的短文字不是标注",
            FigureExtractor.isFigureLabel("A", farLabel, listOf(figure))
        )
    }

    @Test
    fun withoutFiguresNothingIsFiltered() {
        assertFalse(
            "没有插图时不应该剔除任何文字",
            FigureExtractor.isFigureLabel("C", FigureExtractor.Rect(10, 10, 30, 40), emptyList())
        )
    }

    // ------------------------------------------------ 真实照片上的碎片过滤

    /** 用一张更接近真实页面的画布：900×1600。 */
    private fun largeCanvas(): IntArray = IntArray(900 * 1600) { white }

    private fun fillLarge(
        pixels: IntArray,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ) {
        for (y in top until bottom) {
            for (x in left until right) {
                pixels[y * 900 + x] = black
            }
        }
    }

    @Test
    fun thinSliverIsNotExtractedAsFigure() {
        // 真实照片上抽出过 62×1287 的"一条竖线"：又长又窄，不是图
        val pixels = largeCanvas()
        for (y in 40 until 100) for (x in 40 until 840) pixels[y * 900 + x] = black
        fillLarge(pixels, 100, 150, 162, 1437) // 62 × 1287 的细长条

        val result = FigureExtractor.extract(
            pixels, 900, 1600, listOf(FigureExtractor.Rect(40, 40, 840, 100))
        )

        assertTrue(
            "细长条不该被当成插图，实际抽到 ${result.figures.map { "${it.width}x${it.height}" }}",
            result.figures.isEmpty()
        )
    }

    @Test
    fun smallFragmentIsNotExtractedAsFigure() {
        // 真实照片上抽出过 26×152 的短线段
        val pixels = largeCanvas()
        for (y in 40 until 100) for (x in 40 until 840) pixels[y * 900 + x] = black
        fillLarge(pixels, 100, 300, 126, 452)

        val result = FigureExtractor.extract(
            pixels, 900, 1600, listOf(FigureExtractor.Rect(40, 40, 840, 100))
        )

        assertTrue("小碎片不该被当成插图", result.figures.isEmpty())
    }

    @Test
    fun reasonableWideDiagramIsStillExtracted() {
        // 真正该留下的图：500×100 的宽图，既不细长也不小
        val pixels = largeCanvas()
        for (y in 40 until 100) for (x in 40 until 840) pixels[y * 900 + x] = black
        fillLarge(pixels, 150, 300, 650, 340)   // 上边
        fillLarge(pixels, 150, 340, 653, 400)   // 左边
        fillLarge(pixels, 647, 340, 650, 400)   // 右边

        val result = FigureExtractor.extract(
            pixels, 900, 1600, listOf(FigureExtractor.Rect(40, 40, 840, 100))
        )

        assertEquals("正常的宽图不能被误杀", 1, result.figures.size)
    }

    @Test
    fun widerLabelNearFigureIsIncludedInCrop() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 100))
        fill(pixels, 300, 250, 560, 253)
        fill(pixels, 300, 253, 303, 300)
        // 像「DNA」这种比单字母宽的标注：宽 90，位于图下方约 40px
        fill(pixels, 300, 340, 390, 365)
        val label = FigureExtractor.Rect(300, 340, 390, 365)

        val result = FigureExtractor.extract(pixels, width, height, text + label)

        assertEquals(1, result.figures.size)
        val bottom = result.figures.first().bottom
        assertTrue("较宽的标注也应并入裁剪，实际 bottom=$bottom", bottom >= 365)
    }

    @Test
    fun wideSentenceNearFigureIsNotIncludedInCrop() {
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 40, 100))
        fill(pixels, 300, 250, 560, 253)
        fill(pixels, 300, 253, 303, 300)
        // 一整行题干：宽 300，距离同样的 40px
        fill(pixels, 150, 340, 450, 368)
        val sentence = FigureExtractor.Rect(150, 340, 450, 368)

        val result = FigureExtractor.extract(pixels, width, height, text + sentence)

        assertEquals(1, result.figures.size)
        val bottom = result.figures.first().bottom
        assertTrue("整行题干不该被并进插图，实际 bottom=$bottom", bottom < 340)
    }

    @Test
    fun boxWhoseInkOnlySitsAtOneEdgeIsRejected() {
        // 另一种"假插图"：墨迹只在一角，其余全是空白 ——
        // 这是相邻图形的残边被标注链式扩张卷进来的典型样子。
        val pixels = canvas()
        val text = listOf(textBlock(pixels, 20, 60))
        fill(pixels, 100, 100, 130, 130)   // 唯一的墨迹块，位于左上
        // 三个首尾相接的小标注，把框一路往下拉长
        fill(pixels, 100, 160, 140, 185)
        fill(pixels, 100, 205, 140, 230)
        fill(pixels, 100, 250, 140, 275)
        val labels = listOf(
            FigureExtractor.Rect(100, 160, 140, 185),
            FigureExtractor.Rect(100, 205, 140, 230),
            FigureExtractor.Rect(100, 250, 140, 275)
        )

        val result = FigureExtractor.extract(pixels, width, height, text + labels)

        assertTrue(
            "中心空白的框不该被当成插图，实际 ${result.figures.map { "${it.width}x${it.height}" }}",
            result.figures.isEmpty()
        )
    }

    @Test
    fun nearlyBlankRegionIsRejectedByInkDensity() {
        // 真实照片上抽出过一张 136×288 的"纸纹"：标注扩张把空白区域撑成了大框，
        // 但框里几乎没有墨迹。密度判据要能把它剔掉。
        val pixels = largeCanvas()
        for (y in 40 until 100) for (x in 40 until 840) pixels[y * 900 + x] = black
        // 一小块墨迹，周围被一个很大的标注框包住
        fillLarge(pixels, 300, 400, 330, 430)
        val hugeLabel = FigureExtractor.Rect(300, 400, 320, 1500)

        val result = FigureExtractor.extract(pixels, 900, 1600, listOf(
            FigureExtractor.Rect(40, 40, 840, 100),
            hugeLabel
        ))

        assertTrue(
            "空白大框不该被当成插图，实际 ${result.figures.map { "${it.width}x${it.height}" }}",
            result.figures.isEmpty()
        )
    }
}
