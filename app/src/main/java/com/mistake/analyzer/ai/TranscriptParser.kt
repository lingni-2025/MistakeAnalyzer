package com.mistake.analyzer.ai

/**
 * 云端转写的结果：题目与手写笔迹分开返回。
 *
 * 这正是「把题目与笔迹分隔开」的落点——印刷体进题目框，手写进作答记录，
 * 而不是混成一段让用户自己删。
 */
data class AiTranscript(
    val question: String,
    /** 学生手写内容；没有则为空。 */
    val handwriting: String,
    /** 模型原始输出，解析异常时用于排查。 */
    val raw: String
) {
    val isEmpty: Boolean get() = question.isBlank() && handwriting.isBlank()
}

/**
 * 解析转写通道的约定输出：
 *
 * ```
 * 【题目】
 * 18. 解方程：x² - 5x + 6 = 0
 * 【笔迹】
 * 我的答案是 x=2
 * ```
 *
 * 不要求模型输出 JSON：图片输入与 `json_object` 会冲突（本项目已经踩过），
 * 而两段固定标记既避开了这个坑，又能承载「题目 / 笔迹」两个字段。
 *
 * 模型没按格式输出时也要能兜住——宁可整段当题目，也不能把转写结果丢掉。
 */
object TranscriptParser {

    private const val TAG_QUESTION = "【题目】"
    private const val TAG_HANDWRITING = "【笔迹】"

    fun parse(raw: String): AiTranscript {
        val cleaned = stripCodeFence(raw).trim()
        if (cleaned.isEmpty()) return AiTranscript("", "", raw)

        val qIndex = cleaned.indexOf(TAG_QUESTION)
        val hIndex = cleaned.indexOf(TAG_HANDWRITING)

        if (qIndex < 0 && hIndex < 0) {
            // 完全没按格式来：整体当作题目，总比当成失败丢掉强
            return AiTranscript(cleaned, "", raw)
        }

        val question: String
        val handwriting: String
        when {
            qIndex >= 0 && hIndex > qIndex -> {
                question = cleaned.substring(qIndex + TAG_QUESTION.length, hIndex)
                handwriting = cleaned.substring(hIndex + TAG_HANDWRITING.length)
            }
            hIndex >= 0 && qIndex > hIndex -> {
                // 模型把两段顺序写反了，照样能取出来
                handwriting = cleaned.substring(hIndex + TAG_HANDWRITING.length, qIndex)
                question = cleaned.substring(qIndex + TAG_QUESTION.length)
            }
            qIndex >= 0 -> {
                question = cleaned.substring(qIndex + TAG_QUESTION.length)
                handwriting = ""
            }
            else -> {
                question = ""
                handwriting = cleaned.substring(hIndex + TAG_HANDWRITING.length)
            }
        }

        return AiTranscript(question.trim(), handwriting.trim(), raw)
    }

    /** 模型爱用 ``` 包住输出，去掉它免得把围栏也写进题目。 */
    private fun stripCodeFence(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val withoutOpen = trimmed.removePrefix("```")
        val body = withoutOpen.substringAfter('\n', withoutOpen)
        return body.removeSuffix("```").trim()
    }
}
