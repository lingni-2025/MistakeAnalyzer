package com.mistake.analyzer.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL

/** AI 调用失败。kind 用于界面给出可操作的提示。 */
class AiException(message: String, val kind: Kind) : Exception(message) {
    enum class Kind {
        NOT_CONFIGURED,
        NETWORK,
        AUTH,
        RATE_LIMIT,
        BAD_REQUEST,
        SERVER,
        EMPTY_RESPONSE,
        PARSE
    }
}

/** 一条消息内容块。 */
sealed interface ContentPart {
    data class Text(val text: String) : ContentPart

    /** 内联图片，以 data URL 形式发送。 */
    data class Image(
        val base64: String,
        val mimeType: String,
        val detail: String = "high"
    ) : ContentPart
}

/**
 * OpenAI 兼容的对话补全客户端。
 *
 * 只使用平台自带的 [HttpURLConnection] 与 `org.json`，不引入任何网络库。
 * 配置通过 [configProvider] 延迟读取，这样用户在设置页修改后立即生效。
 */
class AiClient(private val configProvider: () -> AiConfig) {

    suspend fun complete(
        systemPrompt: String,
        parts: List<ContentPart>,
        jsonMode: Boolean = false,
        maxTokens: Int = 4096,
        temperature: Double = 0.2
    ): String = withContext(Dispatchers.IO) {
        val config = configProvider()
        if (!config.isConfigured) {
            throw AiException(
                "尚未配置 AI 服务，请先到「设置」填写 API Key",
                AiException.Kind.NOT_CONFIGURED
            )
        }

        var result = try {
            request(config, systemPrompt, parts, jsonMode, maxTokens, temperature)
        } catch (error: AiException) {
            // 部分 OpenAI 兼容服务不接受 response_format，收到 400 时去掉它再试一次。
            // 提示词里本来就要求输出 json，因此降级后仍能拿到结构化结果。
            if (jsonMode && error.kind == AiException.Kind.BAD_REQUEST) {
                request(config, systemPrompt, parts, false, maxTokens, temperature)
            } else {
                throw error
            }
        }

        if (result.content.isBlank()) {
            // 空正文有三种已知来源：JSON Output 偶发返回空、推理模型把预算耗在思考上、
            // 以及图片输入与 response_format 同时使用时模型给不出正文。
            // 所以重试要同时动三处：加大输出预算、提高温度、放弃 JSON 模式。
            // 降级是安全的——提示词本身已要求输出 json，JsonExtract 也能从自由文本里取出对象。
            result = request(
                config = config,
                systemPrompt = systemPrompt,
                parts = parts,
                jsonMode = false,
                maxTokens = (maxTokens * 2).coerceAtMost(MAX_TOKENS_CEILING),
                temperature = (temperature + 0.3).coerceAtMost(1.0)
            )
        }

        if (result.content.isBlank()) {
            throw AiException(describeEmpty(result), AiException.Kind.EMPTY_RESPONSE)
        }
        result.content
    }

    /** 连通性测试：用一次极短的请求校验地址、Key 与模型名。 */
    suspend fun testConnection(): String = complete(
        systemPrompt = "你是一个连通性测试助手。",
        parts = listOf(ContentPart.Text("请只回复四个字：连接成功")),
        maxTokens = 32,
        temperature = 0.0
    ).trim()

    // ------------------------------------------------------------- 内部实现

    /** 一次补全的结果。保留诊断空内容所需的信息，而不是只留下正文。 */
    internal data class Completion(
        val content: String,
        val finishReason: String,
        val reasoningChars: Int
    )

    private fun request(
        config: AiConfig,
        systemPrompt: String,
        parts: List<ContentPart>,
        jsonMode: Boolean,
        maxTokens: Int,
        temperature: Double
    ): Completion {
        val body = buildRequestBody(config, systemPrompt, parts, jsonMode, maxTokens, temperature)
        val url = try {
            URL(config.chatCompletionsUrl())
        } catch (e: MalformedURLException) {
            throw AiException("接口地址格式不正确：${config.baseUrl}", AiException.Kind.BAD_REQUEST)
        }

        val connection = try {
            (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer ${config.apiKey}")
            }
        } catch (e: IOException) {
            throw AiException("无法连接服务器：${e.message ?: "未知错误"}", AiException.Kind.NETWORK)
        }

        return try {
            connection.outputStream.use { output ->
                output.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

            if (code !in 200..299) throw errorFor(code, payload)
            parseCompletion(payload)
        } catch (e: AiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AiException("请求超时，请检查网络或稍后重试", AiException.Kind.NETWORK)
        } catch (e: IOException) {
            throw AiException("网络请求失败：${e.message ?: "未知错误"}", AiException.Kind.NETWORK)
        } finally {
            connection.disconnect()
        }
    }

    private fun buildRequestBody(
        config: AiConfig,
        systemPrompt: String,
        parts: List<ContentPart>,
        jsonMode: Boolean,
        maxTokens: Int,
        temperature: Double
    ): JSONObject {
        val messages = JSONArray()
        if (systemPrompt.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        // 图片只允许出现在 user 消息中（服务端限制）
        messages.put(JSONObject().put("role", "user").put("content", buildUserContent(parts)))

        return JSONObject().apply {
            put("model", config.model)
            put("messages", messages)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            put("stream", false)
            if (jsonMode) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
    }

    /** 纯文字时用字符串形式，兼容性最好；含图片时用内容块数组。 */
    private fun buildUserContent(parts: List<ContentPart>): Any {
        if (parts.all { it is ContentPart.Text }) {
            return parts.filterIsInstance<ContentPart.Text>().joinToString("\n") { it.text }
        }

        val array = JSONArray()
        parts.forEach { part ->
            when (part) {
                is ContentPart.Text -> array.put(
                    JSONObject().put("type", "text").put("text", part.text)
                )

                is ContentPart.Image -> array.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            // 只发 url。detail 是 OpenAI 的可选扩展，部分兼容服务会把它
                            // 当成非法参数直接回 400，而它对识别结果几乎没有影响。
                            JSONObject().put("url", "data:${part.mimeType};base64,${part.base64}")
                        )
                )
            }
        }
        return array
    }

    internal fun parseCompletion(payload: String): Completion {
        val root = try {
            JSONObject(payload)
        } catch (e: Exception) {
            throw AiException(
                "无法解析服务返回内容：${payload.take(120)}",
                AiException.Kind.PARSE
            )
        }
        val choices = root.optJSONArray("choices")
        if (choices == null || choices.length() == 0) return Completion("", "", 0)
        val choice = choices.optJSONObject(0) ?: return Completion("", "", 0)
        val message = choice.optJSONObject("message") ?: return Completion("", "", 0)
        return Completion(
            content = message.optString("content", "").orEmpty(),
            finishReason = choice.optString("finish_reason", "").orEmpty(),
            // 推理模型把思考写在 reasoning_content 里；它撑满预算时 content 就是空的
            reasoningChars = message.optString("reasoning_content", "").length
        )
    }

    /**
     * 把"空内容"翻译成可操作的说明。
     *
     * 光说"返回了空内容"没法判断问题：同样是空 content，被长度截断、被安全策略拦截、
     * 和服务端偶发抽风，处理方式完全不同。
     */
    internal fun describeEmpty(result: Completion): String {
        val detail = buildString {
            append("finish_reason=")
            append(result.finishReason.ifBlank { "未知" })
            if (result.reasoningChars > 0) {
                append("，思考内容 ${result.reasoningChars} 字")
            }
        }
        val advice = when (result.finishReason) {
            "length" ->
                "输出被长度上限截断，通常是思考过程占满了预算。建议到「设置」把模型换成对话模型" +
                    "（如 deepseek-chat），或把题目描述写得更简短"
            "content_filter" -> "内容被服务端安全策略拦截，请调整题目内容"
            else -> "请重试或更换模型"
        }
        return "模型返回了空内容（$detail）。$advice"
    }

    private fun errorFor(code: Int, payload: String): AiException {
        val detail = runCatching {
            JSONObject(payload).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        val suffix = if (detail.isNotBlank()) "：$detail" else ""

        return when (code) {
            401, 403 -> AiException("API Key 无效或没有访问权限$suffix", AiException.Kind.AUTH)
            400 -> AiException("请求被拒绝$suffix", AiException.Kind.BAD_REQUEST)
            404 -> AiException("接口地址或模型名不正确$suffix", AiException.Kind.BAD_REQUEST)
            429 -> AiException("请求过于频繁或额度不足$suffix", AiException.Kind.RATE_LIMIT)
            in 500..599 -> AiException("服务端错误（$code）$suffix", AiException.Kind.SERVER)
            else -> AiException("请求失败（$code）$suffix", AiException.Kind.SERVER)
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 20_000

        /** 带图片或长文生成时服务端耗时较长，读超时留足空间。 */
        private const val READ_TIMEOUT_MS = 180_000

        /** 输出预算上限。重试时可以翻倍，但不能越过服务端通常允许的范围。 */
        private const val MAX_TOKENS_CEILING = 8_192
    }
}
