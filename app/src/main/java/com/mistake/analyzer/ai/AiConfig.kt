package com.mistake.analyzer.ai

/**
 * 一次 AI 请求所需的全部配置。
 *
 * 刻意做成纯数据类，不依赖 `Context`，这样网络层可以在 JVM 单元测试里直接构造。
 */
data class AiConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val visionEnabled: Boolean = true,
    val questionCount: Int = 3
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()

    /** 兼容 OpenAI 协议的对话补全地址。 */
    fun chatCompletionsUrl(): String = baseUrl.trimEnd('/') + "/chat/completions"
}
