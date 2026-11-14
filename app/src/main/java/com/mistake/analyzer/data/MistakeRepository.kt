package com.mistake.analyzer.data

import com.mistake.analyzer.util.ImageStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 错题与练习数据的仓库。对外暴露 [StateFlow]，界面订阅后可在数据变化时自动刷新。
 */
class MistakeRepository(private val dao: MistakeDao) {

    private val _records = MutableStateFlow<List<MistakeRecord>>(emptyList())
    val records: StateFlow<List<MistakeRecord>> = _records.asStateFlow()

    private val _questions = MutableStateFlow<List<PracticeQuestion>>(emptyList())
    val questions: StateFlow<List<PracticeQuestion>> = _questions.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _trash = MutableStateFlow<List<MistakeRecord>>(emptyList())

    /** 回收站内容。 */
    val trash: StateFlow<List<MistakeRecord>> = _trash.asStateFlow()

    suspend fun load() {
        _records.value = dao.queryAll()
        _trash.value = dao.queryTrash()
        _questions.value = dao.queryAllQuestions()
        _loaded.value = true
    }

    /** 新增或更新一条错题，返回其主键。 */
    suspend fun save(record: MistakeRecord): Long {
        val id = if (record.id == 0L) {
            dao.insert(record)
        } else {
            dao.update(record)
            record.id
        }
        load()
        return id
    }

    /**
     * 移入回收站。
     *
     * 刻意不做物理删除，也不动图片文件——两者都要留着，否则「恢复」就无从谈起。
     */
    suspend fun trash(record: MistakeRecord) {
        dao.trash(record.id, System.currentTimeMillis())
        load()
    }

    /** 从回收站恢复。 */
    suspend fun restore(record: MistakeRecord) {
        dao.restore(record.id)
        load()
    }

    /**
     * 从回收站彻底删除：只有这一步才真正清掉数据与图片文件。
     *
     * 图片必须在这里删：记录没了之后路径再无人引用，而这些 JPEG 躺在应用私有目录里，
     * 用户没有任何界面能清理它们，每彻底删除一道带图的错题就会永久漏掉一张照片的空间。
     */
    suspend fun purge(record: MistakeRecord) {
        dao.purge(record.id)
        dao.deleteQuestionsByMistake(record.id)
        ImageStore.deleteAll(record.imagePaths)
        // 抽出来的插图同样是本应用私有目录里的 JPEG，彻底删除时必须一并清掉
        ImageStore.deleteAll(record.figurePaths)
        load()
    }

    suspend fun find(id: Long): MistakeRecord? = dao.queryById(id)

    /** 回写 AI 的识别与分析结果。 */
    suspend fun saveAiAnalysis(id: Long, analysis: String, suggestion: String) {
        dao.updateAiAnalysis(id, analysis, suggestion, System.currentTimeMillis())
        load()
    }

    suspend fun clearAiAnalysis(id: Long) {
        dao.updateAiAnalysis(id, "", "", 0L)
        load()
    }

    // ---------------------------------------------------------------- 练习题

    suspend fun questionsFor(mistakeId: Long): List<PracticeQuestion> = dao.queryQuestions(mistakeId)

    suspend fun questionById(id: Long): PracticeQuestion? = dao.queryQuestionById(id)

    /** 保存一批由 AI 新生成的相似题。 */
    suspend fun saveGeneratedQuestions(questions: List<PracticeQuestion>) {
        if (questions.isEmpty()) return
        dao.insertQuestions(questions)
        load()
    }

    /** 删除某道错题下已生成的全部练习题。 */
    suspend fun clearQuestions(mistakeId: Long) {
        dao.deleteQuestionsByMistake(mistakeId)
        load()
    }

    /**
     * 提交一次作答：写入批改结果，并据此更新所属错题的掌握度。
     *
     * 连续答对 [MasteryLevel.MASTERED_STREAK] 次即判定为「已掌握」；
     * 只要出现未完全正确的作答，连续计数就归零。
     */
    suspend fun submitAnswer(
        question: PracticeQuestion,
        userAnswer: String,
        verdict: PracticeVerdict,
        feedback: String
    ) {
        dao.updateQuestionResult(
            id = question.id,
            userAnswer = userAnswer,
            verdict = verdict.name,
            feedback = feedback,
            answeredAt = System.currentTimeMillis()
        )

        val record = dao.queryById(question.mistakeId)
        if (record != null) {
            val correct = verdict == PracticeVerdict.CORRECT
            dao.updateMastery(
                id = record.id,
                totalAttempts = record.totalAttempts + 1,
                correctAttempts = record.correctAttempts + if (correct) 1 else 0,
                correctStreak = if (correct) record.correctStreak + 1 else 0
            )
        }
        load()
    }
}
