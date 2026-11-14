package com.mistake.analyzer.data

import android.content.Context

/**
 * 可选的 AI 服务商。全部走 OpenAI 兼容的 `/chat/completions` 接口，
 * 因此只要服务商兼容该协议，就能直接接入。
 */
enum class Provider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val model: String,
    val supportsVision: Boolean,
    val hint: String
) {
    DEEPSEEK(
        id = "deepseek",
        label = "DeepSeek",
        baseUrl = "https://api.deepseek.com",
        model = "deepseek-flash",
        supportsVision = true,
        hint = "deepseek-flash 支持图片输入；旧模型名 deepseek-v4-flash-vision-exp 已下线"
    ),
    OPENAI(
        id = "openai",
        label = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        model = "gpt-4o",
        supportsVision = true,
        hint = "gpt-4o 支持图片输入"
    ),
    DASHSCOPE(
        id = "dashscope",
        label = "阿里云百炼（通义千问）",
        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        model = "qwen-vl-max",
        supportsVision = true,
        hint = "qwen-vl-max 支持图片输入"
    ),
    ZHIPU(
        id = "zhipu",
        label = "智谱 AI",
        baseUrl = "https://open.bigmodel.cn/api/paas/v4",
        model = "glm-4v-plus",
        supportsVision = true,
        hint = "glm-4v-plus 支持图片输入"
    ),
    MOONSHOT(
        id = "moonshot",
        label = "Moonshot（Kimi）",
        baseUrl = "https://api.moonshot.cn/v1",
        model = "moonshot-v1-8k-vision-preview",
        supportsVision = true,
        hint = "视觉模型需在控制台单独开通"
    ),
    CUSTOM(
        id = "custom",
        label = "自定义（OpenAI 兼容）",
        baseUrl = "",
        model = "",
        supportsVision = true,
        hint = "填写任意兼容 /chat/completions 的服务地址与模型名"
    );

    companion object {
        fun fromId(id: String?): Provider = entries.firstOrNull { it.id == id } ?: DEEPSEEK
    }
}

/**
 * AI 服务配置的本地存储。
 *
 * API Key 只写入应用私有目录下的 SharedPreferences，不参与备份、不随任何请求以外的方式外传；
 * 应用也没有除 INTERNET 之外的任何权限。
 */
class AiSettings(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var providerId: String
        get() = prefs.getString(KEY_PROVIDER, null) ?: Provider.DEEPSEEK.id
        set(value) = prefs.edit().putString(KEY_PROVIDER, value).apply()

    var baseUrl: String
        get() = prefs.getString(KEY_BASE_URL, null)?.takeIf { it.isNotBlank() }
            ?: Provider.DEEPSEEK.baseUrl
        set(value) = prefs.edit().putString(KEY_BASE_URL, value.trim()).apply()

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    var model: String
        get() = prefs.getString(KEY_MODEL, null)?.takeIf { it.isNotBlank() }
            ?: Provider.DEEPSEEK.model
        set(value) = prefs.edit().putString(KEY_MODEL, value.trim()).apply()

    /** 关闭后只发送文字，用于不支持图片输入的模型。 */
    var visionEnabled: Boolean
        get() = prefs.getBoolean(KEY_VISION, true)
        set(value) = prefs.edit().putBoolean(KEY_VISION, value).apply()

    /** 相似题一次生成的默认数量。 */
    var questionCount: Int
        get() = prefs.getInt(KEY_QUESTION_COUNT, DEFAULT_QUESTION_COUNT)
                .coerceIn(MIN_QUESTION_COUNT, MAX_QUESTION_COUNT)
        set(value) = prefs.edit()
            .putInt(KEY_QUESTION_COUNT, value.coerceIn(MIN_QUESTION_COUNT, MAX_QUESTION_COUNT))
            .apply()

    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()

    fun chatCompletionsUrl(): String = baseUrl.trimEnd('/') + "/chat/completions"

    /** 一次性写入某个预置服务商，避免用户逐项抄写。 */
    fun applyProvider(provider: Provider) {
        prefs.edit()
            .putString(KEY_PROVIDER, provider.id)
            .putString(KEY_BASE_URL, provider.baseUrl)
            .putString(KEY_MODEL, provider.model)
            .putBoolean(KEY_VISION, provider.supportsVision)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "ai_settings"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_VISION = "vision_enabled"
        private const val KEY_QUESTION_COUNT = "question_count"

        const val DEFAULT_QUESTION_COUNT = 3
        const val MIN_QUESTION_COUNT = 1
        const val MAX_QUESTION_COUNT = 6
    }
}
