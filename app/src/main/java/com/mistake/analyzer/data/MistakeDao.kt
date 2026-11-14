package com.mistake.analyzer.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 错题与练习题的数据库访问对象，所有操作都切到 IO 线程执行。 */
class MistakeDao(context: Context) {

    private val helper = MistakeDbHelper(context)

    // ------------------------------------------------------------------ 错题

    suspend fun insert(record: MistakeRecord): Long = withContext(Dispatchers.IO) {
        helper.writableDatabase.insert(DbSchema.TABLE_MISTAKES, null, record.toValues())
    }

    suspend fun update(record: MistakeRecord): Int = withContext(Dispatchers.IO) {
        helper.writableDatabase.update(
            DbSchema.TABLE_MISTAKES,
            record.toValues(),
            "${DbSchema.COL_ID} = ?",
            arrayOf(record.id.toString())
        )
    }

    /**
     * 移入回收站（软删除）。
     *
     * 这里刻意不做物理删除：错题往往积累了很久，误删的代价很高，
     * 而记录留在库里才能被恢复。真正的物理删除只发生在 [purge]。
     */
    suspend fun trash(id: Long, timestamp: Long): Int = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put(DbSchema.COL_DELETED_AT, timestamp) }
        helper.writableDatabase.update(
            DbSchema.TABLE_MISTAKES,
            values,
            "${DbSchema.COL_ID} = ?",
            arrayOf(id.toString())
        )
    }

    /** 从回收站恢复。 */
    suspend fun restore(id: Long): Int = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put(DbSchema.COL_DELETED_AT, 0L) }
        helper.writableDatabase.update(
            DbSchema.TABLE_MISTAKES,
            values,
            "${DbSchema.COL_ID} = ?",
            arrayOf(id.toString())
        )
    }

    /** 物理删除，仅用于从回收站彻底清除。 */
    suspend fun purge(id: Long): Int = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete(
            DbSchema.TABLE_MISTAKES,
            "${DbSchema.COL_ID} = ?",
            arrayOf(id.toString())
        )
    }

    /** 正常错题：deleted_at = 0。 */
    suspend fun queryAll(): List<MistakeRecord> = withContext(Dispatchers.IO) {
        helper.readableDatabase.query(
            DbSchema.TABLE_MISTAKES,
            null,
            "${DbSchema.COL_DELETED_AT} = 0",
            null, null, null,
            "${DbSchema.COL_CREATED_AT} DESC"
        ).use { cursor -> cursor.toRecords() }
    }

    /** 回收站内容：deleted_at > 0，最近删除的排在前面。 */
    suspend fun queryTrash(): List<MistakeRecord> = withContext(Dispatchers.IO) {
        helper.readableDatabase.query(
            DbSchema.TABLE_MISTAKES,
            null,
            "${DbSchema.COL_DELETED_AT} > 0",
            null, null, null,
            "${DbSchema.COL_DELETED_AT} DESC"
        ).use { cursor -> cursor.toRecords() }
    }

    /** 查询单条，包含回收站里的记录——恢复与彻底删除都需要访问它们。 */
    suspend fun queryById(id: Long): MistakeRecord? = withContext(Dispatchers.IO) {
        helper.readableDatabase.query(
            DbSchema.TABLE_MISTAKES,
            null,
            "${DbSchema.COL_ID} = ?",
            arrayOf(id.toString()),
            null, null, null
        ).use { cursor -> cursor.toRecords().firstOrNull() }
    }

    /** 回写 AI 分析结果。 */
    suspend fun updateAiAnalysis(
        id: Long,
        analysis: String,
        suggestion: String,
        generatedAt: Long
    ): Int = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(DbSchema.COL_AI_ANALYSIS, analysis)
            put(DbSchema.COL_AI_SUGGESTION, suggestion)
            put(DbSchema.COL_AI_GENERATED_AT, generatedAt)
        }
        helper.writableDatabase.update(
            DbSchema.TABLE_MISTAKES,
            values,
            "${DbSchema.COL_ID} = ?",
            arrayOf(id.toString())
        )
    }

    /** 回写练习统计与掌握度。 */
    suspend fun updateMastery(
        id: Long,
        totalAttempts: Int,
        correctAttempts: Int,
        correctStreak: Int
    ): Int = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(DbSchema.COL_TOTAL_ATTEMPTS, totalAttempts)
            put(DbSchema.COL_CORRECT_ATTEMPTS, correctAttempts)
            put(DbSchema.COL_CORRECT_STREAK, correctStreak)
        }
        helper.writableDatabase.update(
            DbSchema.TABLE_MISTAKES,
            values,
            "${DbSchema.COL_ID} = ?",
            arrayOf(id.toString())
        )
    }

    // ---------------------------------------------------------------- 练习题

    suspend fun insertQuestions(questions: List<PracticeQuestion>): List<Long> =
        withContext(Dispatchers.IO) {
            if (questions.isEmpty()) return@withContext emptyList()
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                val ids = questions.map { db.insert(DbSchema.TABLE_PRACTICE, null, it.toValues()) }
                db.setTransactionSuccessful()
                ids
            } finally {
                db.endTransaction()
            }
        }

    suspend fun queryQuestions(mistakeId: Long): List<PracticeQuestion> =
        withContext(Dispatchers.IO) {
            helper.readableDatabase.query(
                DbSchema.TABLE_PRACTICE,
                null,
                "${DbSchema.COL_PRACTICE_MISTAKE_ID} = ?",
                arrayOf(mistakeId.toString()),
                null, null,
                "${DbSchema.COL_PRACTICE_ID} ASC"
            ).use { cursor -> cursor.toQuestions() }
        }

    suspend fun queryAllQuestions(): List<PracticeQuestion> = withContext(Dispatchers.IO) {
        helper.readableDatabase.query(
            DbSchema.TABLE_PRACTICE,
            null, null, null, null, null,
            "${DbSchema.COL_PRACTICE_ID} DESC"
        ).use { cursor -> cursor.toQuestions() }
    }

    suspend fun queryQuestionById(id: Long): PracticeQuestion? = withContext(Dispatchers.IO) {
        helper.readableDatabase.query(
            DbSchema.TABLE_PRACTICE,
            null,
            "${DbSchema.COL_PRACTICE_ID} = ?",
            arrayOf(id.toString()),
            null, null, null
        ).use { cursor -> cursor.toQuestions().firstOrNull() }
    }

    suspend fun updateQuestionResult(
        id: Long,
        userAnswer: String,
        verdict: String,
        feedback: String,
        answeredAt: Long
    ): Int = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(DbSchema.COL_PRACTICE_USER_ANSWER, userAnswer)
            put(DbSchema.COL_PRACTICE_ANSWERED, 1)
            put(DbSchema.COL_PRACTICE_VERDICT, verdict)
            put(DbSchema.COL_PRACTICE_FEEDBACK, feedback)
            put(DbSchema.COL_PRACTICE_ANSWERED_AT, answeredAt)
        }
        helper.writableDatabase.update(
            DbSchema.TABLE_PRACTICE,
            values,
            "${DbSchema.COL_PRACTICE_ID} = ?",
            arrayOf(id.toString())
        )
    }

    suspend fun deleteQuestionsByMistake(mistakeId: Long): Int = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete(
            DbSchema.TABLE_PRACTICE,
            "${DbSchema.COL_PRACTICE_MISTAKE_ID} = ?",
            arrayOf(mistakeId.toString())
        )
    }

    // ------------------------------------------------------------ 行 <-> 对象

    private fun MistakeRecord.toValues(): ContentValues = ContentValues().apply {
        if (id != 0L) put(DbSchema.COL_ID, id)
        put(DbSchema.COL_SUBJECT, subject.name)
        put(DbSchema.COL_KNOWLEDGE, knowledgePoint)
        put(DbSchema.COL_TITLE, title)
        put(DbSchema.COL_QUESTION, question)
        put(DbSchema.COL_MY_ANSWER, myAnswer)
        put(DbSchema.COL_CORRECT_ANSWER, correctAnswer)
        put(DbSchema.COL_ERROR_TYPE, errorType.name)
        put(DbSchema.COL_NOTE, note)
        put(DbSchema.COL_IMAGES, imagePaths.joinToString(SEPARATOR))
        put(DbSchema.COL_FIGURES, figurePaths.joinToString(SEPARATOR))
        put(DbSchema.COL_TAGS, tags.joinToString(SEPARATOR))
        put(DbSchema.COL_CREATED_AT, createdAt)
        put(DbSchema.COL_AI_ANALYSIS, aiAnalysis)
        put(DbSchema.COL_AI_SUGGESTION, aiSuggestion)
        put(DbSchema.COL_AI_GENERATED_AT, aiGeneratedAt)
        put(DbSchema.COL_TOTAL_ATTEMPTS, totalAttempts)
        put(DbSchema.COL_CORRECT_ATTEMPTS, correctAttempts)
        put(DbSchema.COL_CORRECT_STREAK, correctStreak)
        put(DbSchema.COL_DELETED_AT, deletedAt)
    }

    private fun PracticeQuestion.toValues(): ContentValues = ContentValues().apply {
        if (id != 0L) put(DbSchema.COL_PRACTICE_ID, id)
        put(DbSchema.COL_PRACTICE_MISTAKE_ID, mistakeId)
        put(DbSchema.COL_PRACTICE_QUESTION, question)
        put(DbSchema.COL_PRACTICE_ANSWER, referenceAnswer)
        put(DbSchema.COL_PRACTICE_EXPLANATION, explanation)
        put(DbSchema.COL_PRACTICE_FOCUS, focusPoint)
        put(DbSchema.COL_PRACTICE_BATCH, batchId)
        put(DbSchema.COL_PRACTICE_CREATED, createdAt)
        put(DbSchema.COL_PRACTICE_USER_ANSWER, userAnswer)
        put(DbSchema.COL_PRACTICE_ANSWERED, if (isAnswered) 1 else 0)
        put(DbSchema.COL_PRACTICE_VERDICT, verdict)
        put(DbSchema.COL_PRACTICE_FEEDBACK, feedback)
        put(DbSchema.COL_PRACTICE_ANSWERED_AT, answeredAt)
    }

    private fun Cursor.toRecords(): List<MistakeRecord> {
        val idIndex = getColumnIndexOrThrow(DbSchema.COL_ID)
        val subjectIndex = getColumnIndexOrThrow(DbSchema.COL_SUBJECT)
        val knowledgeIndex = getColumnIndexOrThrow(DbSchema.COL_KNOWLEDGE)
        val titleIndex = getColumnIndexOrThrow(DbSchema.COL_TITLE)
        val questionIndex = getColumnIndexOrThrow(DbSchema.COL_QUESTION)
        val myAnswerIndex = getColumnIndexOrThrow(DbSchema.COL_MY_ANSWER)
        val correctAnswerIndex = getColumnIndexOrThrow(DbSchema.COL_CORRECT_ANSWER)
        val errorTypeIndex = getColumnIndexOrThrow(DbSchema.COL_ERROR_TYPE)
        val noteIndex = getColumnIndexOrThrow(DbSchema.COL_NOTE)
        val imagesIndex = getColumnIndexOrThrow(DbSchema.COL_IMAGES)
        val figuresIndex = getColumnIndexOrThrow(DbSchema.COL_FIGURES)
        val tagsIndex = getColumnIndexOrThrow(DbSchema.COL_TAGS)
        val createdIndex = getColumnIndexOrThrow(DbSchema.COL_CREATED_AT)
        val aiAnalysisIndex = getColumnIndexOrThrow(DbSchema.COL_AI_ANALYSIS)
        val aiSuggestionIndex = getColumnIndexOrThrow(DbSchema.COL_AI_SUGGESTION)
        val aiGeneratedIndex = getColumnIndexOrThrow(DbSchema.COL_AI_GENERATED_AT)
        val totalAttemptsIndex = getColumnIndexOrThrow(DbSchema.COL_TOTAL_ATTEMPTS)
        val correctAttemptsIndex = getColumnIndexOrThrow(DbSchema.COL_CORRECT_ATTEMPTS)
        val correctStreakIndex = getColumnIndexOrThrow(DbSchema.COL_CORRECT_STREAK)
        val deletedAtIndex = getColumnIndexOrThrow(DbSchema.COL_DELETED_AT)

        val result = ArrayList<MistakeRecord>(count)
        while (moveToNext()) {
            result += MistakeRecord(
                id = getLong(idIndex),
                subject = Subject.fromName(getString(subjectIndex)),
                knowledgePoint = getString(knowledgeIndex).orEmpty(),
                title = getString(titleIndex).orEmpty(),
                question = getString(questionIndex).orEmpty(),
                myAnswer = getString(myAnswerIndex).orEmpty(),
                correctAnswer = getString(correctAnswerIndex).orEmpty(),
                errorType = ErrorType.fromName(getString(errorTypeIndex)),
                note = getString(noteIndex).orEmpty(),
                imagePaths = getString(imagesIndex).toListField(),
                figurePaths = getString(figuresIndex).toListField(),
                tags = getString(tagsIndex).toListField(),
                createdAt = getLong(createdIndex),
                aiAnalysis = getString(aiAnalysisIndex).orEmpty(),
                aiSuggestion = getString(aiSuggestionIndex).orEmpty(),
                aiGeneratedAt = getLong(aiGeneratedIndex),
                totalAttempts = getInt(totalAttemptsIndex),
                correctAttempts = getInt(correctAttemptsIndex),
                correctStreak = getInt(correctStreakIndex),
                deletedAt = getLong(deletedAtIndex)
            )
        }
        return result
    }

    private fun Cursor.toQuestions(): List<PracticeQuestion> {
        val idIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_ID)
        val mistakeIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_MISTAKE_ID)
        val questionIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_QUESTION)
        val answerIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_ANSWER)
        val explanationIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_EXPLANATION)
        val focusIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_FOCUS)
        val batchIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_BATCH)
        val createdIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_CREATED)
        val userAnswerIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_USER_ANSWER)
        val answeredIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_ANSWERED)
        val verdictIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_VERDICT)
        val feedbackIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_FEEDBACK)
        val answeredAtIndex = getColumnIndexOrThrow(DbSchema.COL_PRACTICE_ANSWERED_AT)

        val result = ArrayList<PracticeQuestion>(count)
        while (moveToNext()) {
            result += PracticeQuestion(
                id = getLong(idIndex),
                mistakeId = getLong(mistakeIndex),
                question = getString(questionIndex).orEmpty(),
                referenceAnswer = getString(answerIndex).orEmpty(),
                explanation = getString(explanationIndex).orEmpty(),
                focusPoint = getString(focusIndex).orEmpty(),
                batchId = getLong(batchIndex),
                createdAt = getLong(createdIndex),
                userAnswer = getString(userAnswerIndex).orEmpty(),
                isAnswered = getInt(answeredIndex) == 1,
                verdict = getString(verdictIndex).orEmpty(),
                feedback = getString(feedbackIndex).orEmpty(),
                answeredAt = getLong(answeredAtIndex)
            )
        }
        return result
    }

    private fun String?.toListField(): List<String> =
        this?.split(SEPARATOR)?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    companion object {
        /** 多值字段在单列中的分隔符；路径与标签都不含换行，因此换行是安全的分隔符。 */
        private const val SEPARATOR = "\n"
    }
}
