package com.mistake.analyzer.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 转写结果的解析。
 *
 * 这是整条云端转写链路里唯一能在没有 API Key 的情况下验证到底的部分，
 * 所以要把「模型守规矩」和「模型不守规矩」两种情况都测到位：
 * 线上模型跑偏是常态，解析器必须兜住，不能让用户白等一次请求。
 */
class TranscriptParserTest {

    @Test
    fun parsesQuestionAndHandwritingSections() {
        val raw = """
            【题目】
            18. 解方程：x² - 5x + 6 = 0
            解：原式可化为
            【笔迹】
            我的答案是 x=2
            忘记考虑 x=3 了
        """.trimIndent()

        val result = TranscriptParser.parse(raw)

        assertEquals(
            "18. 解方程：x² - 5x + 6 = 0\n解：原式可化为",
            result.question
        )
        assertEquals("我的答案是 x=2\n忘记考虑 x=3 了", result.handwriting)
    }

    @Test
    fun emptyHandwritingSectionYieldsBlankHandwriting() {
        val raw = "【题目】\n求小车加速度\n【笔迹】\n"

        val result = TranscriptParser.parse(raw)

        assertEquals("求小车加速度", result.question)
        assertTrue("没有手写时手写段应为空", result.handwriting.isEmpty())
    }

    @Test
    fun outputWithoutAnyTagIsTreatedAsQuestion() {
        val raw = "18. 解方程：x² - 5x + 6 = 0"

        val result = TranscriptParser.parse(raw)

        assertEquals("模型没按格式输出时，整段都应保留为题目", raw, result.question)
        assertTrue(result.handwriting.isEmpty())
    }

    @Test
    fun onlyQuestionTagIsHandled() {
        val raw = "【题目】\n求阴影部分面积"

        val result = TranscriptParser.parse(raw)

        assertEquals("求阴影部分面积", result.question)
        assertTrue(result.handwriting.isEmpty())
    }

    @Test
    fun swappedSectionOrderStillParses() {
        val raw = "【笔迹】\n我算成了 5\n【题目】\n化简下列分式"

        val result = TranscriptParser.parse(raw)

        assertEquals("化简下列分式", result.question)
        assertEquals("我算成了 5", result.handwriting)
    }

    @Test
    fun codeFenceIsStripped() {
        val raw = "```text\n【题目】\n解不等式 2x+1>3\n【笔迹】\nx>1\n```"

        val result = TranscriptParser.parse(raw)

        assertEquals("解不等式 2x+1>3", result.question)
        assertEquals("x>1", result.handwriting)
    }

    @Test
    fun blankResponseProducesEmptyResult() {
        val result = TranscriptParser.parse("   \n  ")

        assertTrue(result.isEmpty)
        assertEquals("", result.question)
    }

    @Test
    fun rawIsPreservedForTroubleshooting() {
        val raw = "【题目】\n某题"

        assertEquals("原始输出要留着，便于排查模型跑偏", raw, TranscriptParser.parse(raw).raw)
    }
}
