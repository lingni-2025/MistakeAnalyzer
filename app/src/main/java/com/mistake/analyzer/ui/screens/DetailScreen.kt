package com.mistake.analyzer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistake.analyzer.R
import com.mistake.analyzer.data.MasteryLevel
import com.mistake.analyzer.domain.AdviceEngine
import com.mistake.analyzer.ui.MistakeViewModel
import com.mistake.analyzer.ui.components.ErrorTypeBadge
import com.mistake.analyzer.ui.components.LocalImage
import com.mistake.analyzer.ui.components.MasteryBadge
import com.mistake.analyzer.ui.components.SectionCard
import com.mistake.analyzer.ui.components.SubjectBadge
import com.mistake.analyzer.ui.components.TagChips
import com.mistake.analyzer.ui.components.formatDateTime
import com.mistake.analyzer.util.ImageStore

/** 错题详情页：原始记录、AI 分析结果、相似题练习入口。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    viewModel: MistakeViewModel,
    recordId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onPractice: (Long) -> Unit
) {
    val records by viewModel.records.collectAsStateWithLifecycle()
    val allQuestions by viewModel.questions.collectAsStateWithLifecycle()
    val aiRunning by viewModel.aiRunning.collectAsStateWithLifecycle()
    val aiStatus by viewModel.aiStatus.collectAsStateWithLifecycle()
    val aiError by viewModel.aiError.collectAsStateWithLifecycle()

    val record = remember(records, recordId) { records.firstOrNull { it.id == recordId } }
    val practiceCount = remember(allQuestions, recordId) {
        allQuestions.count { it.mistakeId == recordId }
    }
    val answeredCount = remember(allQuestions, recordId) {
        allQuestions.count { it.mistakeId == recordId && it.isAnswered }
    }

    var showDeleteDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = { Text("错题详情", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    if (record != null) {
                        IconButton(onClick = { onEdit(recordId) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = "编辑"
                            )
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = "删除"
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        val current = record
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SubjectBadge(current.subject)
                            Spacer(Modifier.width(6.dp))
                            ErrorTypeBadge(current.errorType)
                            Spacer(Modifier.weight(1f))
                            MasteryBadge(current.masteryLevel)
                        }
                        if (current.title.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = current.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (current.knowledgePoint.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "知识点：${current.knowledgePoint}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "录入于 ${formatDateTime(current.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (current.tags.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            TagChips(tags = current.tags)
                        }
                    }
                }

                SectionCard(title = "AI 分析", iconRes = R.drawable.ic_ai) {
                    Text(
                        text = "让 AI 重新识别这道题并诊断错因。已有题目文字时无需照片也能分析。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))

                    Button(
                        onClick = {
                            viewModel.analyzeMistake(
                                imagePaths = current.imagePaths,
                                question = current.question,
                                myAnswer = current.myAnswer,
                                correctAnswer = current.correctAnswer
                            ) { analysis ->
                                viewModel.saveRecord(
                                    current.copy(
                                        question = analysis.question.ifBlank { current.question },
                                        myAnswer = analysis.myAnswer.ifBlank { current.myAnswer },
                                        correctAnswer = analysis.correctAnswer
                                            .ifBlank { current.correctAnswer },
                                        knowledgePoint = analysis.knowledgePoint
                                            .ifBlank { current.knowledgePoint },
                                        errorType = analysis.errorType,
                                        note = current.note.ifBlank { analysis.analysis },
                                        aiAnalysis = analysis.analysis,
                                        aiSuggestion = analysis.suggestion,
                                        aiGeneratedAt = System.currentTimeMillis()
                                    )
                                ) { }
                            }
                        },
                        enabled = !aiRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (aiRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(aiStatus.ifBlank { "处理中…" })
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (current.hasAiAnalysis) "重新分析" else "AI 识别并分析")
                        }
                    }

                    if (current.aiAnalysis.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        AiBlock(title = "错因分析", body = current.aiAnalysis)
                    }
                    if (current.aiSuggestion.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        AiBlock(title = "改进建议", body = current.aiSuggestion)
                    }
                    if (current.aiGeneratedAt > 0L) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "分析时间：${formatDateTime(current.aiGeneratedAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SectionCard(title = "相似题练习", iconRes = R.drawable.ic_quiz) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = practiceCount.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "已生成",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = answeredCount.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "已作答",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = current.correctStreak.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "连续答对",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            viewModel.generateQuestions(
                                record = current,
                                count = viewModel.aiSettings.questionCount
                            ) { onPractice(current.id) }
                        },
                        enabled = !aiRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (aiRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(aiStatus.ifBlank { "生成中…" })
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (practiceCount > 0) {
                                    "再生成 ${viewModel.aiSettings.questionCount} 道"
                                } else {
                                    "生成 ${viewModel.aiSettings.questionCount} 道相似题"
                                }
                            )
                        }
                    }

                    if (practiceCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onPractice(current.id) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_quiz),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("去练习")
                            }
                            OutlinedButton(
                                onClick = { viewModel.clearQuestions(current.id) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("清空题目")
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "连续答对 ${MasteryLevel.MASTERED_STREAK} 次即判定为「已掌握」",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SectionCard(title = "题目", iconRes = R.drawable.ic_edit) {
                    Text(
                        text = current.question.ifBlank { "未填写题目内容" },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }

                SectionCard(title = "我的答案", iconRes = R.drawable.ic_close) {
                    Text(
                        text = current.myAnswer.ifBlank { "未填写" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                SectionCard(title = "正确答案", iconRes = R.drawable.ic_check) {
                    Text(
                        text = current.correctAnswer.ifBlank { "未填写" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                SectionCard(title = "错因与笔记", iconRes = R.drawable.ic_lightbulb) {
                    Text(
                        text = current.errorType.definition,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (current.note.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(text = current.note, style = MaterialTheme.typography.bodyLarge)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "规则建议：${AdviceEngine.adviceFor(current.errorType)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (current.figurePaths.isNotEmpty()) {
                    SectionCard(title = "题目配图", iconRes = R.drawable.ic_camera) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            current.figurePaths.forEach { path ->
                                LocalImage(
                                    path = path,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            Text(
                                text = "这些图是从原始照片里自动提取出来的，方便单独查看或抄写。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (current.imagePaths.isNotEmpty()) {
                    SectionCard(title = "题目图片", iconRes = R.drawable.ic_camera) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            current.imagePaths.forEach { path ->
                                LocalImage(
                                    path = path,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val target = record
    if (showDeleteDialog && target != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("移到回收站？") },
            text = {
                Text(
                    "这道错题会移入回收站，随时可以恢复；题目图片与已生成的相似题都会一并保留。" +
                        "需要彻底删除时，再到回收站里清除。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        // 软删除：不能删图片，否则从回收站恢复出来会是没有图的空壳
                        viewModel.deleteRecord(target) { onBack() }
                    }
                ) {
                    Text("移入回收站", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            }
        )
    }

    val error = aiError
    if (error != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissAiError() },
            title = { Text("AI 调用失败") },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissAiError() }) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun AiBlock(title: String, body: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(text = body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
