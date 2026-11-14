package com.mistake.analyzer.ai

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/**
 * 用本地 HTTP 服务器验证请求构造与响应解析，不需要任何真实 API Key。
 */
class AiClientTest {

    private lateinit var server: HttpServer
    private var port = 0

    private var lastBody: String? = null
    private var lastAuth: String? = null

    private var responseStatus = 200
    private var defaultResponse = ""
    private val queuedResponses = ArrayDeque<String>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/chat/completions") { exchange ->
            lastBody = exchange.requestBody.bufferedReader().readText()
            lastAuth = exchange.requestHeaders.getFirst("Authorization")
            val payload = if (queuedResponses.isNotEmpty()) {
                queuedResponses.removeFirst()
            } else {
                defaultResponse
            }
            val bytes = payload.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(responseStatus, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        port = server.address.port
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun sendsTextAndImageAsContentBlocks() = runBlocking {
        defaultResponse = envelope("识别完成")

        val reply = client().complete(
            systemPrompt = "你是老师",
            parts = listOf(
                ContentPart.Text("看看这张图"),
                ContentPart.Image(base64 = "QUJD", mimeType = "image/jpeg")
            )
        )

        assertEquals("识别完成", reply)
        assertEquals("Bearer test-key", lastAuth)

        val body = JSONObject(lastBody!!)
        assertEquals("deepseek-flash", body.getString("model"))
        assertEquals(false, body.getBoolean("stream"))

        val messages = body.getJSONArray("messages")
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("你是老师", messages.getJSONObject(0).getString("content"))

        val userMessage = messages.getJSONObject(1)
        assertEquals("user", userMessage.getString("role"))

        val content = userMessage.getJSONArray("content")
        assertEquals("text", content.getJSONObject(0).getString("type"))
        assertEquals("看看这张图", content.getJSONObject(0).getString("text"))

        val imageUrl = content.getJSONObject(1).getJSONObject("image_url")
        assertEquals("data:image/jpeg;base64,QUJD", imageUrl.getString("url"))
    }

    @Test
    fun keepsPlainStringContentWhenOnlyText() = runBlocking {
        defaultResponse = envelope("ok")

        client().complete(
            systemPrompt = "sys",
            parts = listOf(ContentPart.Text("只发文字"))
        )

        val content = JSONObject(lastBody!!)
            .getJSONArray("messages")
            .getJSONObject(1)
            .get("content")

        assertTrue("纯文字时应使用字符串形式以最大化兼容性", content is String)
        assertEquals("只发文字", content)
    }

    @Test
    fun enablesJsonModeWhenRequested() = runBlocking {
        defaultResponse = envelope("{}")

        client().complete(
            systemPrompt = "请输出 json 对象",
            parts = listOf(ContentPart.Text("出题")),
            jsonMode = true
        )

        val body = JSONObject(lastBody!!)
        assertEquals("json_object", body.getJSONObject("response_format").getString("type"))
    }

    @Test
    fun imageRequestWithoutJsonModeOmitsResponseFormat() = runBlocking {
        // 云端转写走的就是这条路径：带图 + 关闭 json 模式。
        // 「图片输入 + json_object」会让模型返回空正文，这个组合必须守住。
        defaultResponse = envelope("【题目】\n某题\n【笔迹】\n")

        client().complete(
            systemPrompt = "转写",
            parts = listOf(
                ContentPart.Text("转写这张图"),
                ContentPart.Image(base64 = "QUJD", mimeType = "image/jpeg")
            ),
            jsonMode = false
        )

        val body = JSONObject(lastBody!!)
        assertNull(
            "带图片时不能带 response_format，否则模型会给空回复",
            body.opt("response_format")
        )

        val content = body.getJSONArray("messages")
            .getJSONObject(1)
            .getJSONArray("content")
        val imagePart = content.getJSONObject(1)
        assertEquals("image_url", imagePart.getString("type"))
        assertEquals(
            "data:image/jpeg;base64,QUJD",
            imagePart.getJSONObject("image_url").getString("url")
        )
    }

    @Test
    fun mapsUnauthorizedToAuthError() = runBlocking {
        responseStatus = 401
        defaultResponse = """{"error":{"message":"Invalid API key"}}"""

        val error = failureOf {
            client().complete("sys", listOf(ContentPart.Text("hi")))
        }

        assertEquals(AiException.Kind.AUTH, error.kind)
        assertTrue(error.message!!.contains("Invalid API key"))
    }

    @Test
    fun mapsRateLimitAndServerErrors() = runBlocking {
        responseStatus = 429
        defaultResponse = """{"error":{"message":"rate limited"}}"""
        assertEquals(
            AiException.Kind.RATE_LIMIT,
            failureOf { client().complete("sys", listOf(ContentPart.Text("hi"))) }.kind
        )

        responseStatus = 503
        defaultResponse = "upstream unavailable"
        assertEquals(
            AiException.Kind.SERVER,
            failureOf { client().complete("sys", listOf(ContentPart.Text("hi"))) }.kind
        )
    }

    @Test
    fun retriesOnceWhenModelReturnsEmptyContent() = runBlocking {
        // 官方说明 JSON Output 有概率返回空 content，客户端应当自动重试一次
        queuedResponses.addLast(envelope(""))
        queuedResponses.addLast(envelope("第二次成功"))

        val reply = client().complete("sys", listOf(ContentPart.Text("hi")))

        assertEquals("第二次成功", reply)
        assertTrue(queuedResponses.isEmpty())
    }

    @Test
    fun surfacesEmptyResponseWhenRetryAlsoEmpty() = runBlocking {
        defaultResponse = envelope("")

        val error = failureOf {
            client().complete("sys", listOf(ContentPart.Text("hi")))
        }

        assertEquals(AiException.Kind.EMPTY_RESPONSE, error.kind)
    }

    @Test
    fun reportsNotConfiguredWithoutSendingRequest() = runBlocking {
        val error = failureOf {
            AiClient {
                AiConfig(baseUrl = "http://127.0.0.1:$port", apiKey = "", model = "m")
            }.complete("sys", listOf(ContentPart.Text("hi")))
        }

        assertEquals(AiException.Kind.NOT_CONFIGURED, error.kind)
        assertNull("未配置时不应发出任何请求", lastBody)
    }

    // ------------------------------------------------------------------ 辅助

    private fun client(config: AiConfig = defaultConfig()) = AiClient { config }

    private fun defaultConfig() = AiConfig(
        baseUrl = "http://127.0.0.1:$port",
        apiKey = "test-key",
        model = "deepseek-flash"
    )

    private fun envelope(content: String): String =
        """{"choices":[{"message":{"role":"assistant","content":${JSONObject.quote(content)}}}]}"""

    private inline fun failureOf(block: () -> Unit): AiException {
        val thrown = runCatching { block() }.exceptionOrNull()
        assertTrue("期望抛出 AiException，实际是 $thrown", thrown is AiException)
        return thrown as AiException
    }
}
