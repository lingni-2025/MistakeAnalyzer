package com.mistake.analyzer.ai

import com.mistake.analyzer.data.AiSettings
import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.PracticeQuestion
import com.mistake.analyzer.data.PracticeVerdict
import com.mistake.analyzer.util.ImageCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** AI 识别与错因分析的结果。 */
data class MistakeAnalysis(
    val question: String,
    val myAnswer: String,
    val correctAnswer: String,
    val knowledgePoint: String,
    val errorType: ErrorType,
    val analysis: String,
    val suggestion: String
)

/** AI 生成的一道相似题（尚未落库）。 */
data class GeneratedQuestion(
    val question: String,
    val answer: String,
    val explanation: String,
    val focusPoint: String
)

/** AI 批改结果。 */
data class GradingResult(
    val verdict: PracticeVerdict,
    val feedback: String,
    val correctAnswer: String
)

/**
 * 面向业务场景的 AI 服务：识别并分析错题、生成相似题、批改作答。
 */
class AiService(
    private val settings: AiSettings,
    private val client: AiClient = AiClient {
        AiConfig(
            baseUrl = settings.baseUrl,
            apiKey = settings.apiKey,
            model = settings.model,
            visionEnabled = settings.visionEnabled,
            questionCount = settings.questionCount
        )
    }
) {

    /**
     * 识别错题并给出错因分析。
     *
     * 图片会先压缩再以 base64 内联发送；如果用户关闭了图片识别或没有图片，
     * 则退化为纯文本分析。
     */
    suspend fun analyzeMistake(
        imageFiles: List<File>,
        question: String,
        myAnswer: String,
        correctAnswer: String
    ): MistakeAnalysis {
        // 图片解码与压缩是重活，必须离开主线程；否则一张大图就能让界面卡死甚至 ANR
        val images = withContext(Dispatchers.IO) { encodeImages(imageFiles) }

        // 用户明明给了图片、开关也开着，却一张都没编码成功，那是读取或压缩失败，
        // 不能悄悄退化成纯文字分析，否则用户会以为 AI 没认出图里的内容。
        if (imageFiles.isNotEmpty() && settings.visionEnabled && images.isEmpty()) {
            throw AiException(
                "图片读取失败，请重新拍照或从相册重新选择",
                AiException.Kind.BAD_REQUEST
            )
        }

        if (images.isEmpty() && question.isBlank()) {
            val reason = if (imageFiles.isNotEmpty() && !settings.visionEnabled) {
                "当前模型未开启图片识别，请在「设置」中开启，或手动填写题目文字"
            } else {
                "请先拍照上传题目，或手动填写题目文字"
            }
            throw AiException(reason, AiException.Kind.BAD_REQUEST)
        }

        val parts = buildList {
            add(
                ContentPart.Text(
                    AiPrompts.analyzeUserPrompt(question, myAnswer, correctAnswer, images.size)
                )
            )
            images.forEach { add(ContentPart.Image(it.base64, it.mimeType)) }
        }

        val raw = try {
            client.complete(
                systemPrompt = AiPrompts.ANALYZE_SYSTEM,
                parts = parts,
                // 带图片时不强制 JSON 模式。官方图像理解文档的所有示例都不带
                // response_format，而实践中「图片输入 + json_object」会让模型返回空正文
                // （纯文本时两者能共存，这正是纯文本通、图片不通的原因）。
                // 提示词已要求输出 json，JsonExtract 也能从自由文本里取出对象。
                jsonMode = images.isEmpty(),
                maxTokens = 8192
            )
        } catch (error: AiException) {
            // 带图请求被拒，最常见的原因就是当前模型不接受图片输入。
            // 把这一点直接写进提示里，用户才知道该去关掉图片识别开关。
            if (images.isNotEmpty() && error.kind == AiException.Kind.BAD_REQUEST) {
                throw AiException(
                    "${error.message}。也可能是当前模型（${settings.model}）不支持图片识别，" +
                        "可到「设置」关闭图片识别后改用文字描述。",
                    error.kind
                )
            }
            throw error
        }

        val json = JsonExtract.objectFrom(raw)
            ?: throw AiException("模型返回的内容不是合法 json，请重试", AiException.Kind.PARSE)

        return MistakeAnalysis(
            question = json.optString("question").trim(),
            myAnswer = json.optString("myAnswer").trim(),
            correctAnswer = json.optString("correctAnswer").trim(),
            knowledgePoint = json.optString("knowledgePoint").trim(),
            errorType = ErrorType.fromName(json.optString("errorType").trim().uppercase()),
            analysis = json.optString("analysis").trim(),
            suggestion = json.optString("suggestion").trim()
        )
    }

    /** 围绕一道错题生成指定数量的相似题。 */
    suspend fun generateQuestions(record: MistakeRecord, count: Int): List<GeneratedQuestion> {
        val raw = client.complete(
            systemPrompt = AiPrompts.GENERATE_SYSTEM,
            parts = listOf(ContentPart.Text(AiPrompts.generateUserPrompt(record, count))),
            jsonMode = true,
            maxTokens = 8192,
            temperature = 0.7
        )

        val json = JsonExtract.objectFrom(raw)
            ?: throw AiException("模型返回的内容不是合法 json，请重试", AiException.Kind.PARSE)
        val array = json.optJSONArray("questions")
            ?: throw AiException("模型返回的内容缺少 questions 字段", AiException.Kind.PARSE)

        val questions = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val text = item.optString("question").trim()
                if (text.isEmpty()) continue
                add(
                    GeneratedQuestion(
                        question = text,
                        answer = item.optString("answer").trim(),
                        explanation = item.optString("explanation").trim(),
                        focusPoint = item.optString("focusPoint").trim()
                    )
                )
            }
        }

        if (questions.isEmpty()) {
            throw AiException("模型没有生成有效题目，请重试", AiException.Kind.EMPTY_RESPONSE)
        }
        return questions.take(count)
    }

    /** 批改学生对某道练习题的作答。 */
    suspend fun grade(question: PracticeQuestion, userAnswer: String): GradingResult {
        val raw = client.complete(
            systemPrompt = AiPrompts.GRADE_SYSTEM,
            parts = listOf(ContentPart.Text(AiPrompts.gradeUserPrompt(question, userAnswer))),
            jsonMode = true,
            maxTokens = 4096
        )

        val json = JsonExtract.objectFrom(raw)
            ?: throw AiException("模型返回的内容不是合法 json，请重试", AiException.Kind.PARSE)

        return GradingResult(
            verdict = PracticeVerdict.fromName(json.optString("verdict").trim()),
            feedback = json.optString("feedback").trim(),
            correctAnswer = json.optString("correctAnswer").trim()
        )
    }

    /** 连通性测试：校验地址、Key 与模型名是否可用。 */
    suspend fun testConnection(): String = client.testConnection()

    /**
     * 纯转写：把印刷题目与学生手写分开，不做错因分析。
     *
     * 走同一个多模态模型，但不使用 json 模式——图片输入与 `json_object` 会冲突，
     * 而这里只需要两段固定标记的纯文本，正好避开那个坑，
     * 也让「题目」和「笔迹」天然分成两个字段。
     */
    suspend fun transcribeQuestion(imageFiles: List<File>): AiTranscript {
        if (imageFiles.isEmpty()) {
            throw AiException(
                "请先拍照或从相册选择题目图片",
                AiException.Kind.BAD_REQUEST
            )
        }
        if (!settings.visionEnabled) {
            throw AiException(
                "云端转写需要图片识别，请到「设置」中打开图片识别开关",
                AiException.Kind.BAD_REQUEST
            )
        }

        val images = withContext(Dispatchers.IO) { encodeImages(imageFiles) }
        if (images.isEmpty()) {
            throw AiException(
                "图片读取失败，请重新拍照或重新选择",
                AiException.Kind.BAD_REQUEST
            )
        }

        val parts = buildList {
            add(ContentPart.Text(AiPrompts.transcribeUserPrompt(images.size)))
            images.forEach { add(ContentPart.Image(it.base64, it.mimeType)) }
        }

        val raw = try {
            client.complete(
                systemPrompt = AiPrompts.TRANSCRIBE_SYSTEM,
                parts = parts,
                // 保持关闭：带图 + json_object 会让模型返回空正文
                jsonMode = false,
                maxTokens = 4096,
                // 转写是抄写任务，不需要发挥，温度压到最低
                temperature = 0.1
            )
        } catch (error: AiException) {
            if (error.kind == AiException.Kind.BAD_REQUEST) {
                throw AiException(
                    "${error.message}。也可能是当前模型（${settings.model}）不支持图片识别，" +
                        "可在「设置」里换用支持视觉的模型。",
                    error.kind
                )
            }
            throw error
        }

        val transcript = TranscriptParser.parse(raw)
        if (transcript.isEmpty) {
            throw AiException(
                "模型没有转写出任何内容，请重试，或换一张更清晰、更端正的照片",
                AiException.Kind.EMPTY_RESPONSE
            )
        }
        return transcript
    }

    /** 依据设置决定是否附带图片；关闭图片识别时只发送文字。 */
    private fun encodeImages(files: List<File>): List<ImageCompressor.Encoded> {
        if (!settings.visionEnabled || files.isEmpty()) return emptyList()
        return files.take(MAX_IMAGES).mapNotNull { ImageCompressor.encode(it) }
    }

    private companion object {
        /** 一次分析最多附带几张图，避免请求体过大。 */
        const val MAX_IMAGES = 6
    }
}
