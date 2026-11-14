package com.mistake.analyzer.ai

import org.json.JSONObject

/**
 * 从模型回复中提取 json 对象。
 *
 * 即使启用了 JSON Output，模型仍可能把结果包在 ``` 代码块里，或在前后带上
 * 一句解释。这里按花括号配对扫描，取第一个完整的对象。
 */
internal object JsonExtract {

    fun objectFrom(raw: String): JSONObject? {
        val text = raw.trim()
        val start = text.indexOf('{')
        if (start < 0) return null
        val end = matchingBrace(text, start) ?: return null
        val candidate = text.substring(start, end + 1)
        return runCatching { JSONObject(candidate) }.getOrNull()
    }

    /** 返回与 [start] 处左花括号配对的右花括号下标；扫描时跳过字符串字面量。 */
    private fun matchingBrace(text: String, start: Int): Int? {
        var depth = 0
        var inString = false
        var escaped = false

        for (index in start until text.length) {
            val char = text[index]
            when {
                escaped -> escaped = false
                inString && char == '\\' -> escaped = true
                char == '"' -> inString = !inString
                inString -> Unit
                char == '{' -> depth++
                char == '}' -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
        return null
    }
}
