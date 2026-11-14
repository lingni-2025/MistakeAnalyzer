package com.mistake.analyzer.ai

import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.PracticeQuestion

/**
 * 提示词模板。
 *
 * 启用 JSON Output 时，服务端要求提示词里必须出现 json 字样并给出输出样例，
 * 因此每个 system prompt 都显式写明了 json 结构与取值约束。
 */
internal object AiPrompts {

    val ANALYZE_SYSTEM: String = """
        你是一位经验丰富的一线教师，擅长批改作业与诊断学生的错题。

        你会收到一道题目的文字描述或照片，以及学生自己的作答记录。请完成以下任务：

        最重要的一条：必须把「印刷的题目」和「学生手写的笔迹」严格分开。
        - question 字段只能写印刷体的题干原文。学生的答案、批注、订正、打勾打叉、
          划线、草稿，一个字都不要混进 question。
        - 学生的这些手写内容归到 myAnswer；如果是订正或反思性质的批注，写到 analysis 里。
        - 实际经验：学生常用蓝笔或红笔作答，试卷印刷体通常是黑色。
          同一张图里如果出现明显不同的两种笔色，彩色字迹基本就是学生写的。
        - 如果某段字迹无法判断是印刷体还是手写，宁可不要放进 question，
          并在 analysis 里补一句「有若干字迹疑似手写，未计入题干」。

        其余任务：
        1. 还原题目原文；收到图片时，只转写印刷体部分
        2. 识别学生的作答内容（含手写笔迹）
        3. 给出正确答案与关键解题步骤
        4. 归纳本题对应的知识点，控制在 12 个字以内
        5. 判断学生的错因类型，必须从下列英文标识中选择一个：
           CONCEPT（概念不清）、CALCULATION（计算失误）、MISREAD（审题不清）、
           METHOD（方法不当）、MEMORY（记忆不牢）、CARELESS（粗心大意）、
           INCOMPLETE（表述不全）、TIME（时间不足）、UNKNOWN（其他原因）
        6. 分析学生出错的根本原因，不要只是复述错误现象
        7. 给出具体、可执行的改进建议

        必须只输出一个 json 对象，不要输出任何解释性文字或代码块标记。json 格式如下：
        {
          "question": "题目原文（只含印刷体）",
          "myAnswer": "学生的作答（含手写笔迹）",
          "correctAnswer": "正确答案与关键步骤",
          "knowledgePoint": "知识点",
          "errorType": "CALCULATION",
          "analysis": "错因分析，2 到 4 句",
          "suggestion": "改进建议，2 到 4 句"
        }
    """.trimIndent()

    fun analyzeUserPrompt(
        question: String,
        myAnswer: String,
        correctAnswer: String,
        imageCount: Int
    ): String = buildString {
        if (imageCount > 0) {
            appendLine("我上传了 $imageCount 张错题照片。")
            appendLine("注意：只把图片中印刷的题目转写进 question，")
            appendLine("我用笔写的答案、批注、订正不要混进题目，请放进 myAnswer。")
        }
        if (question.isNotBlank()) appendLine("题目文字：$question")
        if (myAnswer.isNotBlank()) appendLine("我的作答：$myAnswer")
        if (correctAnswer.isNotBlank()) appendLine("已知的正确答案：$correctAnswer")
        append("请按上述 json 格式输出分析结果。")
    }

    /**
     * 云端转写通道。
     *
     * 与 [ANALYZE_SYSTEM] 不同：这里不做错因分析，只把「印刷的题目」与
     * 「学生的手写」分开转写，用来补上离线按颜色分离覆盖不到的黑笔、铅笔场景。
     */
    val TRANSCRIBE_SYSTEM: String = """
        你是一位严谨的试卷录入员。我会给你题目照片，请把「印刷的题目」和「学生的手写笔迹」分开转写。

        判断依据（按重要性排序）：
        1. 字形与排版：印刷体笔画均匀、字号一致、字距固定、基线对齐；手写常歪斜、大小不一、有连笔。
        2. 位置：手写常出现在行间、页边、题干下方、括号内，或紧挨着印刷文字。
        3. 内容与语序：手写更像学生口吻，例如「我的答案是」「忘了」「选 B」「不会」。
        4. 颜色：学生常用蓝笔或红笔，印刷体多为黑色。
           但很多学生也用黑笔；颜色相同时绝不能靠颜色判断，必须回到前三条。

        硬性要求：
        - 【题目】段逐字保留印刷体原文，不要改写、不要补全、不要解题、不要加自己的标注。
        - 学生手写的一切内容（答案、批注、订正、勾叉、划线、草稿）都放进【笔迹】段。
        - 没有手写内容时，【笔迹】段留空。
        - 只输出这两段，不要任何解释、不要代码块标记。

        输出格式（严格照此）：
        【题目】
        ……
        【笔迹】
        ……
    """.trimIndent()

    fun transcribeUserPrompt(imageCount: Int): String = buildString {
        appendLine("我上传了 $imageCount 张题目照片。")
        appendLine("请只转写印刷的题目原文，并把我手写的内容单独放进【笔迹】段。")
        append("如果某段实在无法判断是印刷体还是手写，优先放进【笔迹】段，不要污染题目。")
    }

    val GENERATE_SYSTEM: String = """        你是一位命题老师。请围绕给定错题所考查的知识点，设计用于检验学生是否真正掌握的相似题。

        要求：
        1. 每道题都必须考查同一个核心知识点，但情境、数据、问法要有所变化，不能只是把数字换掉
        2. 难度与原题相当或略高
        3. 每道题都要给出参考答案和解题要点
        4. 题目表述完整、可以独立作答，学生不需要参考原题
        5. 如果原题是选择题，生成的新题也保持选择题形式

        必须只输出一个 json 对象，不要输出任何解释性文字或代码块标记。json 格式如下：
        {
          "questions": [
            {
              "question": "题目内容",
              "answer": "参考答案",
              "explanation": "解题要点",
              "focusPoint": "本题考查的知识点"
            }
          ]
        }
    """.trimIndent()

    fun generateUserPrompt(record: MistakeRecord, count: Int): String = buildString {
        appendLine("请生成 $count 道相似题。")
        appendLine()
        appendLine("原错题信息：")
        appendLine("- 学科：${record.subject.label}")
        if (record.knowledgePoint.isNotBlank()) {
            appendLine("- 知识点：${record.knowledgePoint}")
        }
        appendLine("- 题目：${record.question.ifBlank { record.title.ifBlank { "（未填写）" } }}")
        if (record.correctAnswer.isNotBlank()) {
            appendLine("- 正确答案：${record.correctAnswer}")
        }
        appendLine("- 学生当时的错因：${record.errorType.label}")
        if (record.aiAnalysis.isNotBlank()) {
            appendLine("- 已诊断出的问题：${record.aiAnalysis}")
        }
        appendLine()
        append("请按上述 json 格式输出题目。")
    }

    val GRADE_SYSTEM: String = """
        你是一位严谨的老师。学生刚刚作答了一道练习题，请判断其是否正确。

        要求：
        1. 先独立解答这道题，得到标准答案
        2. 再与学生的作答比较，判断他是否真正掌握了本题的知识点
        3. 不要因为书写风格或表达差异就判错，重点关注思路和结果
        4. 如果学生答案部分正确，要指出对在哪里、缺了什么
        5. 点评要简短具体，2 到 4 句

        必须只输出一个 json 对象，不要输出任何解释性文字或代码块标记。json 格式如下：
        {
          "verdict": "CORRECT",
          "feedback": "点评",
          "correctAnswer": "标准答案与关键步骤"
        }

        verdict 只能取 CORRECT（完全正确）、PARTIAL（部分正确）、WRONG（错误）三者之一。
    """.trimIndent()

    fun gradeUserPrompt(question: PracticeQuestion, userAnswer: String): String = buildString {
        appendLine("题目：${question.question}")
        if (question.referenceAnswer.isNotBlank()) {
            appendLine("出题时给出的参考答案（仅供你比对）：${question.referenceAnswer}")
        }
        appendLine()
        appendLine("学生的作答：$userAnswer")
        appendLine()
        append("请按上述 json 格式输出批改结果。")
    }
}
