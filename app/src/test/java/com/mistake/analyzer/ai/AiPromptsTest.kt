package com.mistake.analyzer.ai

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 提示词契约。
 *
 * 提示词是「能不能把题目和笔迹分开」的实际决定因素，但它只是一段字符串，
 * 改代码时很容易被顺手删掉一两句而毫无报错。这里把关键约束钉住：
 * 谁想删，测试先报错。
 */
class AiPromptsTest {

    @Test
    fun transcribePromptDeclaresBothSections() {
        val prompt = AiPrompts.TRANSCRIBE_SYSTEM

        assertTrue("必须约定【题目】标记，解析器依赖它", prompt.contains("【题目】"))
        assertTrue("必须约定【笔迹】标记，解析器依赖它", prompt.contains("【笔迹】"))
    }

    @Test
    fun transcribePromptForbidsRelyingOnColorAlone() {
        val prompt = AiPrompts.TRANSCRIBE_SYSTEM

        assertTrue(
            "必须明确提醒：黑笔与印刷体同色，不能靠颜色判断",
            prompt.contains("黑笔")
        )
        assertTrue(
            "必须强调颜色相同时要回到字形与语序",
            prompt.contains("颜色")
        )
        assertTrue(
            "必须禁止改写题干",
            prompt.contains("不要改写") || prompt.contains("逐字")
        )
    }

    @Test
    fun transcribeUserPromptBiasesAmbiguityIntoHandwriting() {
        val prompt = AiPrompts.transcribeUserPrompt(1)

        assertTrue(
            "无法判断时宁可归入手写段，避免污染题目",
            prompt.contains("优先放进【笔迹】段")
        )
    }

    @Test
    fun analyzePromptKeepsHandwritingOutOfQuestion() {
        val prompt = AiPrompts.ANALYZE_SYSTEM

        assertTrue(
            "分析通道必须要求 question 只放印刷体",
            prompt.contains("印刷体")
        )
        assertTrue(
            "分析通道也要说明手写内容该放哪里",
            prompt.contains("myAnswer")
        )
    }

    @Test
    fun analyzeUserPromptTellsModelToSplitWhenImagesPresent() {
        val prompt = AiPrompts.analyzeUserPrompt("", "", "", imageCount = 2)

        assertTrue("带图时要提醒分开手写与印刷体", prompt.contains("myAnswer"))
        assertTrue("并且要明确不要混进题目", prompt.contains("不要混进题目"))
    }
}
