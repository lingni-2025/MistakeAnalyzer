package com.mistake.analyzer.data

/** 学科。固定枚举，便于统计与筛选保持一致。 */
enum class Subject(val label: String) {
    MATH("数学"),
    CHINESE("语文"),
    ENGLISH("英语"),
    PHYSICS("物理"),
    CHEMISTRY("化学"),
    BIOLOGY("生物"),
    HISTORY("历史"),
    GEOGRAPHY("地理"),
    POLITICS("政治"),
    OTHER("其他");

    companion object {
        fun fromName(raw: String?): Subject = entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

/** 错因分类。每类都带有定义与针对性建议，供错因分析使用。 */
enum class ErrorType(val label: String, val definition: String) {
    CONCEPT("概念不清", "对定义、定理或公式的理解不到位，导致方向性错误"),
    CALCULATION("计算失误", "运算过程出错、抄错数字或单位换算错误"),
    MISREAD("审题不清", "漏看或误读题干条件与问法，答非所问"),
    METHOD("方法不当", "解题思路或方法选择有误，步骤无法推进"),
    MEMORY("记忆不牢", "公式、定理、单词、年代等记忆类内容出错"),
    CARELESS("粗心大意", "书写、抄写、填涂等低级失误"),
    INCOMPLETE("表述不全", "答案不完整，缺少必要步骤、单位或结论"),
    TIME("时间不足", "时间分配不合理，会做的题没有做完"),
    UNKNOWN("其他原因", "暂未明确归因");

    companion object {
        fun fromName(raw: String?): ErrorType = entries.firstOrNull { it.name == raw } ?: UNKNOWN
    }
}

/** 掌握程度。由相似题练习的正确率推导。 */
enum class MasteryLevel(val label: String, val description: String) {
    NEW("未练习", "还没有做过相似题练习"),
    LEARNING("练习中", "已开始练习，但尚未连续答对"),
    MASTERED("已掌握", "已连续答对达标，判定为掌握");

    companion object {
        /** 连续答对多少题判定为已掌握。 */
        const val MASTERED_STREAK = 2

        fun fromStored(value: Int): MasteryLevel = entries.getOrElse(value) { NEW }

        fun of(correctStreak: Int, totalAttempts: Int): MasteryLevel = when {
            correctStreak >= MASTERED_STREAK -> MASTERED
            totalAttempts > 0 -> LEARNING
            else -> NEW
        }
    }
}

/** 一条错题记录。 */
data class MistakeRecord(
    val id: Long = 0L,
    val subject: Subject = Subject.MATH,
    val knowledgePoint: String = "",
    val title: String = "",
    val question: String = "",
    val myAnswer: String = "",
    val correctAnswer: String = "",
    val errorType: ErrorType = ErrorType.UNKNOWN,
    val note: String = "",
    val imagePaths: List<String> = emptyList(),
    /** 从题目照片里自动抠出来的插图（几何图、函数图像等），单独保存。 */
    val figurePaths: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    // ---- AI 分析结果 ----
    val aiAnalysis: String = "",
    val aiSuggestion: String = "",
    val aiGeneratedAt: Long = 0L,
    // ---- 掌握度 ----
    val totalAttempts: Int = 0,
    val correctAttempts: Int = 0,
    val correctStreak: Int = 0,
    /** 删除时间戳（毫秒）。0 表示正常，大于 0 表示已移入回收站。 */
    val deletedAt: Long = 0L
) {
    /** 列表页展示用的一句话摘要。 */
    val summary: String
        get() = when {
            question.isNotBlank() -> question.trim().lineSequence().first().take(80)
            title.isNotBlank() -> title
            else -> "未填写题目内容"
        }

    val masteryLevel: MasteryLevel
        get() = MasteryLevel.of(correctStreak, totalAttempts)

    val hasAiAnalysis: Boolean get() = aiAnalysis.isNotBlank() || aiSuggestion.isNotBlank()
}

/** 由 AI 生成的一道相似练习题，同时承载学生的作答结果。 */
data class PracticeQuestion(
    val id: Long = 0L,
    val mistakeId: Long,
    val question: String,
    val referenceAnswer: String = "",
    val explanation: String = "",
    val focusPoint: String = "",
    val batchId: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val userAnswer: String = "",
    val isAnswered: Boolean = false,
    val verdict: String = "",
    val feedback: String = "",
    val answeredAt: Long = 0L
) {
    val isCorrect: Boolean get() = verdict == PracticeVerdict.CORRECT.name
}

/** 批改结论。 */
enum class PracticeVerdict(val label: String) {
    CORRECT("正确"),
    PARTIAL("部分正确"),
    WRONG("错误");

    companion object {
        fun fromName(raw: String?): PracticeVerdict =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WRONG
    }
}
