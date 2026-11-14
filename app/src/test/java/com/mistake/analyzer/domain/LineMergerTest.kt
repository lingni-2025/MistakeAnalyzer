package com.mistake.analyzer.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LineMergerTest {

    private fun line(
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        confidence: Float = 0.9f
    ) = LineMerger.Line(text, left, top, right, bottom, confidence)

    @Test
    fun paddleTextWinsWhereBothDetectTheSameLine() {
        val paddle = listOf(line("b.骨髓造血干细胞的细胞核中", 100, 300, 700, 350))
        val mlkit = listOf(line("b.骨髓造血子细胞的细胞核中", 100, 302, 700, 352))

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals(1, merged.size)
        assertEquals("b.骨髓造血干细胞的细胞核中", merged.first().text)
    }

    @Test
    fun lineOnlyMlKitFoundIsKept() {
        val paddle = listOf(line("(2)图甲过程③中,核糖体移动方向为", 100, 400, 700, 450))
        // Paddle 漏检的一整行提问，ML Kit 读到了
        val mlkit = listOf(
            line("(2)图甲过程③中,核糖体休移动方问为", 100, 402, 700, 452),
            line("若过程③合成的蛋白质由60个氨基酸构成", 100, 300, 700, 350)
        )

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals(2, merged.size)
        assertEquals(
            "漏检的行必须补回来",
            true,
            merged.any { it.text.startsWith("若过程③") }
        )
    }

    @Test
    fun lineOnlyPaddleFoundIsKept() {
        val paddle = listOf(line("以分离，形成 RNA-DNA 杂交体", 100, 200, 700, 250))

        val merged = LineMerger.merge(paddle, emptyList())

        assertEquals(1, merged.size)
    }

    @Test
    fun mlKitSplitOfOneVisualLineDoesNotDuplicate() {
        // Paddle 把这一行切成两块，ML Kit 是整行：加起来覆盖满了，就不该再补
        val paddle = listOf(
            line("过程③特有的碱基配对方式为", 100, 500, 400, 550),
            line("制合成该蛋白质的基因至少含", 400, 500, 700, 550)
        )
        val mlkit = listOf(line("过程③特有的碱基配对方式为制合成该蛋白质的基因至少含", 100, 501, 700, 551))

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals("不该出现重复行", 2, merged.size)
    }

    @Test
    fun paddleSplitOfOneVisualLineDoesNotDuplicate() {
        // 反过来：Paddle 一整块，ML Kit 拆成两段 —— 两段都被覆盖，都该丢掉
        val paddle = listOf(line("过程③特有的碱基配对方式为制合成该蛋白质的基因", 100, 500, 700, 550))
        val mlkit = listOf(
            line("过程③特有的碱基配对方式为", 100, 501, 400, 551),
            line("制合成该蛋白质的基因", 400, 501, 700, 551)
        )

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals(1, merged.size)
    }

    @Test
    fun shortNoiseFromMlKitIsIgnored() {
        val paddle = emptyList<LineMerger.Line>()
        val mlkit = listOf(
            line("E", 100, 100, 120, 130),
            line("z", 200, 100, 215, 130),
            line("R环", 300, 100, 340, 130)
        )

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals("单字噪声不该被补进来", 0, merged.size)
    }

    @Test
    fun mergedLinesAreSortedInReadingOrder() {
        val paddle = listOf(
            line("第二行", 100, 300, 400, 350),
            line("第一行", 100, 100, 400, 150)
        )
        val mlkit = listOf(line("中间的行", 100, 200, 400, 250))

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals(listOf("第一行", "中间的行", "第二行"), merged.map { it.text })
    }

    @Test
    fun duplicatedPrefixFromMlKitIsStripped() {
        // 真实情形：ML Kit 把两行并成一个框，前半段 Paddle 已经单独认出来了
        val paddle = listOf(
            line("过程③特有的碱基配对方式为", 100, 500, 420, 550)
        )
        val mlkit = listOf(
            line("过程③特有的碱基配对方式为 :若过程③合成的蛋白质由 60个氨基酸构成,则控", 100, 501, 720, 551)
        )

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals(2, merged.size)
        assertEquals(
            "重复的前缀应被剥掉",
            ":若过程③合成的蛋白质由 60个氨基酸构成,则控",
            merged[1].text.trim()
        )
    }

    @Test
    fun sameLineWithDifferentTextFromMlKitIsDropped() {
        // 实测：同一行，Paddle 读对「造血干细胞」，ML Kit 读成「造血王细胞」
        val paddle = listOf(line("b.骨髓造血干细胞的细胞核中", 100, 400, 620, 450))
        val mlkit = listOf(line("b.骨髓造血王细胞的细胞核中", 100, 401, 620, 451))

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals("同一行不该出现两个版本", 1, merged.size)
        assertEquals("b.骨髓造血干细胞的细胞核中", merged.first().text)
    }

    @Test
    fun fallbackThatBecomesTooShortAfterStrippingIsDropped() {
        val paddle = listOf(line("过程③特有的碱基配对方式为", 100, 500, 420, 550))
        // 剥掉前缀后只剩 2 个字，不值得补
        val mlkit = listOf(line("过程③特有的碱基配对方式为 甲", 100, 501, 720, 551))

        val merged = LineMerger.merge(paddle, mlkit)

        assertEquals(1, merged.size)
    }
}
