package com.mistake.analyzer.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mistake.analyzer.MistakeApp
import com.mistake.analyzer.ai.AiException
import com.mistake.analyzer.ai.AiService
import com.mistake.analyzer.ai.AiTranscript
import com.mistake.analyzer.ai.GradingResult
import com.mistake.analyzer.ai.MistakeAnalysis
import com.mistake.analyzer.data.AiSettings
import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.PracticeQuestion
import com.mistake.analyzer.data.Subject
import com.mistake.analyzer.util.BackupService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class MistakeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MistakeApp
    private val repository = app.repository
    private val aiService: AiService = app.aiService

    val aiSettings: AiSettings = app.aiSettings

    val records: StateFlow<List<MistakeRecord>> = repository.records

    val questions: StateFlow<List<PracticeQuestion>> = repository.questions

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _subjectFilter = MutableStateFlow<Subject?>(null)
    val subjectFilter: StateFlow<Subject?> = _subjectFilter.asStateFlow()

    private val _errorTypeFilter = MutableStateFlow<ErrorType?>(null)
    val errorTypeFilter: StateFlow<ErrorType?> = _errorTypeFilter.asStateFlow()

    // ------------------------------------------------------------ AI 调用状态

    private val _aiRunning = MutableStateFlow(false)
    val aiRunning: StateFlow<Boolean> = _aiRunning.asStateFlow()

    private val _aiStatus = MutableStateFlow("")
    val aiStatus: StateFlow<String> = _aiStatus.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    /**
     * 启动阶段读取本地数据失败的提示。
     *
     * 数据库在首次打开时才会真正建表或迁移，一旦那里出问题，异常会跑在协程里；
     * 这里必须拦住它，否则整个应用会直接崩掉、连界面都看不到。
     */
    private val _startupError = MutableStateFlow<String?>(null)
    val startupError: StateFlow<String?> = _startupError.asStateFlow()

    /** 应用了搜索关键词与筛选条件后的错题列表。 */
    val filteredRecords: StateFlow<List<MistakeRecord>> = combine(
        repository.records,
        _query,
        _subjectFilter,
        _errorTypeFilter
    ) { list, query, subject, errorType ->
        val keyword = query.trim()
        list.filter { record ->
            val keywordMatches = keyword.isEmpty() || record.matchesKeyword(keyword)
            val subjectMatches = subject == null || record.subject == subject
            val errorMatches = errorType == null || record.errorType == errorType
            keywordMatches && subjectMatches && errorMatches
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            try {
                repository.load()
            } catch (error: Throwable) {
                _startupError.value = buildString {
                    append("读取本地数据失败：")
                    append(error.message ?: error::class.java.simpleName)
                }
            }
        }
    }

    // ---------------------------------------------------------------- 搜索筛选

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun onSubjectFilterChange(value: Subject?) {
        _subjectFilter.value = value
    }

    fun onErrorTypeFilterChange(value: ErrorType?) {
        _errorTypeFilter.value = value
    }

    fun clearFilters() {
        _query.value = ""
        _subjectFilter.value = null
        _errorTypeFilter.value = null
    }

    // ------------------------------------------------------------------ 错题

    fun saveRecord(record: MistakeRecord, onSaved: (Long) -> Unit) {
        viewModelScope.launch {
            val id = repository.save(record)
            onSaved(id)
        }
    }

    /** 回收站里的错题。 */
    val trashRecords: StateFlow<List<MistakeRecord>> = repository.trash

    /**
     * 移到回收站。
     *
     * 这是软删除：列表里不再显示，但数据与图片都保留，可以恢复。
     * 真正的物理删除只发生在 [purgeRecord]。
     */
    fun deleteRecord(record: MistakeRecord, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.trash(record)
            onDeleted()
        }
    }

    /** 从回收站恢复。 */
    fun restoreRecord(record: MistakeRecord, onRestored: () -> Unit = {}) {
        viewModelScope.launch {
            repository.restore(record)
            onRestored()
        }
    }

    /** 从回收站彻底清除，同时删掉图片与练习题。 */
    fun purgeRecord(record: MistakeRecord, onPurged: () -> Unit = {}) {
        viewModelScope.launch {
            repository.purge(record)
            onPurged()
        }
    }

    // ---------------------------------------------------------------- 备份

    private val _backupRunning = MutableStateFlow(false)
    val backupRunning: StateFlow<Boolean> = _backupRunning.asStateFlow()

    /** 把当前错题（不含回收站）连同图片导出到 [uri]。 */
    fun exportBackup(uri: Uri, onResult: (Boolean, String) -> Unit) {
        if (_backupRunning.value) return
        viewModelScope.launch {
            _backupRunning.value = true
            try {
                val count = BackupService.export(app, uri, repository.records.value)
                onResult(true, "已导出 $count 道错题")
            } catch (error: Throwable) {
                onResult(false, "导出失败：${error.message ?: error::class.java.simpleName}")
            } finally {
                _backupRunning.value = false
            }
        }
    }

    /**
     * 从 [uri] 导入备份。
     *
     * 导入一律作为新记录追加，不覆盖、不去重：备份恢复最怕的是「以为恢复了、其实被合并掉了」，
     * 宁可多几条让用户自己删，也不能悄悄丢。
     */
    fun importBackup(uri: Uri, onResult: (Boolean, String) -> Unit) {
        if (_backupRunning.value) return
        viewModelScope.launch {
            _backupRunning.value = true
            var imported = 0
            try {
                val records = BackupService.prepareImport(app, uri)
                records.forEach { record ->
                    repository.save(record)
                    imported++
                }
                onResult(true, "已导入 $imported 道错题")
            } catch (error: Throwable) {
                val detail = error.message ?: error::class.java.simpleName
                onResult(
                    false,
                    if (imported > 0) "已导入 $imported 道后中断：$detail" else "导入失败：$detail"
                )
            } finally {
                _backupRunning.value = false
            }
        }
    }

    suspend fun findRecord(id: Long): MistakeRecord? = repository.find(id)

    fun dismissAiError() {
        _aiError.value = null
    }

    fun dismissStartupError() {
        _startupError.value = null
    }

    // ---------------------------------------------------------------- AI 功能

    /** 识别错题照片并给出错因分析。 */
    fun analyzeMistake(
        imagePaths: List<String>,
        question: String,
        myAnswer: String,
        correctAnswer: String,
        onSuccess: (MistakeAnalysis) -> Unit
    ) {
        if (_aiRunning.value) return
        viewModelScope.launch {
            _aiRunning.value = true
            _aiStatus.value = "正在识别题目并分析错因…"
            try {
                val analysis = aiService.analyzeMistake(
                    imageFiles = imagePaths.map(::File),
                    question = question,
                    myAnswer = myAnswer,
                    correctAnswer = correctAnswer
                )
                onSuccess(analysis)
            } catch (error: Throwable) {
                _aiError.value = error.toUserMessage()
            } finally {
                _aiRunning.value = false
                _aiStatus.value = ""
            }
        }
    }

    /** 把分析结果写回错题记录。 */
    fun saveAnalysis(recordId: Long, analysis: String, suggestion: String) {
        if (recordId == 0L) return
        viewModelScope.launch { repository.saveAiAnalysis(recordId, analysis, suggestion) }
    }

    /**
     * 用云端多模态模型转写题目，并把印刷体与手写笔迹分开。
     *
     * 与本地 OCR 互补：OCR 靠颜色分离笔迹，黑笔场景无能为力；
     * 云端模型能靠字形与语序判断，但需要网络、API Key 与费用。
     */
    fun transcribeQuestion(
        imagePaths: List<String>,
        onSuccess: (AiTranscript) -> Unit
    ) {
        if (_aiRunning.value) return
        viewModelScope.launch {
            _aiRunning.value = true
            _aiStatus.value = "正在用云端模型转写题目…"
            try {
                val transcript = aiService.transcribeQuestion(imagePaths.map(::File))
                onSuccess(transcript)
            } catch (error: Throwable) {
                _aiError.value = error.toUserMessage()
            } finally {
                _aiRunning.value = false
                _aiStatus.value = ""
            }
        }
    }

    /** 生成相似题并落库，成功后回到生成的题目数量。 */
    fun generateQuestions(record: MistakeRecord, count: Int, onSuccess: (Int) -> Unit) {
        if (_aiRunning.value) return
        viewModelScope.launch {
            _aiRunning.value = true
            _aiStatus.value = "正在生成 $count 道相似题…"
            try {
                val generated = aiService.generateQuestions(record, count)
                val batchId = System.currentTimeMillis()
                val questions = generated.map { item ->
                    PracticeQuestion(
                        mistakeId = record.id,
                        question = item.question,
                        referenceAnswer = item.answer,
                        explanation = item.explanation,
                        focusPoint = item.focusPoint,
                        batchId = batchId
                    )
                }
                repository.saveGeneratedQuestions(questions)
                onSuccess(questions.size)
            } catch (error: Throwable) {
                _aiError.value = error.toUserMessage()
            } finally {
                _aiRunning.value = false
                _aiStatus.value = ""
            }
        }
    }

    suspend fun questionsFor(mistakeId: Long): List<PracticeQuestion> =
        repository.questionsFor(mistakeId)

    fun clearQuestions(mistakeId: Long) {
        viewModelScope.launch { repository.clearQuestions(mistakeId) }
    }

    /** 提交练习作答，交给 AI 批改后更新掌握度。 */
    fun submitAnswer(
        question: PracticeQuestion,
        userAnswer: String,
        onGraded: (GradingResult) -> Unit
    ) {
        if (_aiRunning.value) return
        viewModelScope.launch {
            _aiRunning.value = true
            _aiStatus.value = "正在批改…"
            try {
                val result = aiService.grade(question, userAnswer)
                repository.submitAnswer(
                    question = question,
                    userAnswer = userAnswer,
                    verdict = result.verdict,
                    feedback = result.feedback
                )
                onGraded(result)
            } catch (error: Throwable) {
                _aiError.value = error.toUserMessage()
            } finally {
                _aiRunning.value = false
                _aiStatus.value = ""
            }
        }
    }

    /** 测试 AI 连接是否可用。 */
    fun testAiConnection(onResult: (Boolean, String) -> Unit) {
        if (_aiRunning.value) return
        viewModelScope.launch {
            _aiRunning.value = true
            _aiStatus.value = "正在测试连接…"
            try {
                val reply = aiService.testConnection()
                onResult(true, reply.ifBlank { "连接成功" })
            } catch (error: Throwable) {
                onResult(false, error.toUserMessage())
            } finally {
                _aiRunning.value = false
                _aiStatus.value = ""
            }
        }
    }
}

/** 把异常转成用户能看懂的一句话。 */
private fun Throwable.toUserMessage(): String = when (this) {
    is AiException -> message ?: "AI 调用失败"
    else -> message?.takeIf { it.isNotBlank() }?.let { "AI 调用失败：$it" } ?: "AI 调用失败，请稍后重试"
}

private fun MistakeRecord.matchesKeyword(keyword: String): Boolean {
    val haystack = buildString {
        append(title); append('\n')
        append(question); append('\n')
        append(myAnswer); append('\n')
        append(correctAnswer); append('\n')
        append(note); append('\n')
        append(knowledgePoint); append('\n')
        append(subject.label); append('\n')
        append(errorType.label); append('\n')
        append(aiAnalysis); append('\n')
        append(aiSuggestion); append('\n')
        append(tags.joinToString(" "))
    }
    return haystack.contains(keyword, ignoreCase = true)
}
