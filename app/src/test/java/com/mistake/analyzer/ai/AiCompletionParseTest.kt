package com.mistake.analyzer.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖「服务端返回 200，但 content 是空的」这种情况的识别。
 *
 * 推理模型把输出预算耗在 reasoning_content 上时返回的正是这种响应。
 * 旧实现只看到空 content 就报「请重试或更换模型」，既不指向原因，
 * 也无法区分「被长度截断」和「服务端偶发抽风」。
 */
class AiCompletionParseTest {

    private val client = AiClient {
        AiConfig(
            baseUrl = "https://api.deepseek.com",
            apiKey = "test-key",
            model = "deepseek-flash"
        )
    }

    @Test
    fun readsContentAndFinishReason() {
        val payload = """
            {"choices":[{"finish_reason":"stop","message":{"content":"连接成功"}}]}
        """.trimIndent()

        val result = client.parseCompletion(payload)

        assertEquals("连接成功", result.content)
        assertEquals("stop", result.finishReason)
        assertEquals(0, result.reasoningChars)
    }

    @Test
    fun detectsReasoningModelThatRanOutOfBudget() {
        // 思考有内容、正文为空、且被长度截断——推理模型预算耗尽的典型响应
        val payload = """
            {"choices":[{"finish_reason":"length","message":{"content":"","reasoning_content":"推理过程"}}]}
        """.trimIndent()

        val result = client.parseCompletion(payload)

        assertTrue(result.content.isBlank())
        assertEquals("length", result.finishReason)
        assertEquals(4, result.reasoningChars)
    }

    @Test
    fun truncatedReasoningExplainsItselfInsteadOfAskingForARetry() {
        val payload = """
            {"choices":[{"finish_reason":"length","message":{"content":"","reasoning_content":"推理过程"}}]}
        """.trimIndent()

        val message = client.describeEmpty(client.parseCompletion(payload))

        // 必须点出真正的原因，而不是笼统地让人重试
        assertTrue(message.contains("length"))
        assertTrue(message.contains("思考内容"))
        assertTrue(message.contains("deepseek-chat"))
    }

    @Test
    fun contentFilterIsReportedSeparately() {
        val payload = """
            {"choices":[{"finish_reason":"content_filter","message":{"content":""}}]}
        """.trimIndent()

        val message = client.describeEmpty(client.parseCompletion(payload))

        assertTrue(message.contains("content_filter"))
        assertTrue(message.contains("安全策略"))
    }

    @Test
    fun missingChoicesYieldsBlankResult() {
        val result = client.parseCompletion("""{"choices":[]}""")

        assertTrue(result.content.isBlank())
        assertTrue(result.finishReason.isBlank())
    }

    @Test
    fun malformedPayloadIsReportedAsParseFailure() {
        val error = runCatching { client.parseCompletion("not json") }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiException.Kind.PARSE, (error as AiException).kind)
    }
}
