package com.mistake.analyzer.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistake.analyzer.R
import com.mistake.analyzer.data.MasteryLevel
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.PracticeQuestion
import com.mistake.analyzer.data.PracticeVerdict
import com.mistake.analyzer.ui.MistakeViewModel
import com.mistake.analyzer.ui.components.EmptyHint
import com.mistake.analyzer.ui.components.LabeledText
import com.mistake.analyzer.ui.components.MasteryBadge
import com.mistake.analyzer.ui.components.StatTile

/** 相似题练习页：作答、AI 批改与掌握度反馈。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeScreen(
    viewModel: MistakeViewModel,
    mistakeId: Long,
    onBack: () -> Unit
) {
    val records by viewModel.records.collectAsStateWithLifecycle()
    val allQuestions by viewModel.questions.collectAsStateWithLifecycle()
    val aiRunning by viewModel.aiRunning.collectAsStateWithLifecycle()
    val aiError by viewModel.aiError.collectAsStateWithLifecycle()

    val record = remember(records, mistakeId) { records.firstOrNull { it.id == mistakeId } }
    val questions = remember(allQuestions, mistakeId) {
        allQuestions.filter { it.mistakeId == mistakeId }.sortedBy { it.id }
    }

    var answers by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var gradingId by remember { mutableStateOf<Long?>(null) }

    // 批改结束（无论成功失败）后都要解除按钮的等待态
    LaunchedEffect(aiRunning) {
        if (!aiRunning) gradingId = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = { Text("相似题练习", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "返回"
                        )
                    }
                }
            )
        }
    ) { padding ->
        val current = record
        if (current == null || questions.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                EmptyHint(
                    iconRes = R.drawable.ic_quiz,
                    title = "还没有可练习的相似题",
                    description = "回到错题详情页，点击「生成相似题」，让 AI 出几道题来检验你是否真的掌握了。"
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    MasteryOverview(
                        record = current,
                        answered = questions.count { it.isAnswered },
                        total = questions.size
                    )
                }

                itemsIndexed(questions, key = { _, question -> question.id }) { index, question ->
                    PracticeCard(
                        index = index,
                        question = question,
                        answer = answers[question.id].orEmpty(),
                        submitting = gradingId == question.id && aiRunning,
                        onAnswerChange = { text -> answers = answers + (question.id to text) },
                        onSubmit = {
                            gradingId = question.id
                            viewModel.submitAnswer(
                                question = question,
                                userAnswer = answers[question.id].orEmpty().trim()
                            ) {
                                gradingId = null
                            }
                        }
                    )
                }
            }
        }
    }

    val error = aiError
    if (error != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissAiError() },
            title = { Text("批改失败") },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissAiError() }) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun MasteryOverview(
    record: MistakeRecord,
    answered: Int,
    total: Int
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_quiz),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "掌握度",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                MasteryBadge(record.masteryLevel)
            }

            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatTile(value = "$answered/$total", label = "本轮已答")
                StatTile(
                    value = "${record.correctAttempts}/${record.totalAttempts}",
                    label = "累计正确"
                )
                StatTile(
                    value = record.correctStreak.toString(),
                    label = "连续答对",
                    accent = MaterialTheme.colorScheme.secondary
                )
            }

            Spacer(Modifier.height(16.dp))
            val fraction = if (total == 0) 0f else answered.toFloat() / total
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))
            Text(
                text = "连续答对 ${MasteryLevel.MASTERED_STREAK} 次即判定为「已掌握」；" +
                    "只要出现未完全正确的作答，连续计数就会归零。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PracticeCard(
    index: Int,
    question: PracticeQuestion,
    answer: String,
    submitting: Boolean,
    onAnswerChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "第 ${index + 1} 题",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (question.isAnswered) {
                    VerdictBadge(question.verdict)
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(text = question.question, style = MaterialTheme.typography.bodyLarge)

            if (question.isAnswered) {
                Spacer(Modifier.height(12.dp))
                LabeledText(label = "我的作答", value = question.userAnswer)

                if (question.feedback.isNotBlank()) {
                    val verdict = PracticeVerdict.fromName(question.verdict)
                    val container = when (verdict) {
                        PracticeVerdict.CORRECT -> MaterialTheme.colorScheme.secondaryContainer
                        PracticeVerdict.PARTIAL -> MaterialTheme.colorScheme.tertiaryContainer
                        PracticeVerdict.WRONG -> MaterialTheme.colorScheme.errorContainer
                    }
                    val content = when (verdict) {
                        PracticeVerdict.CORRECT -> MaterialTheme.colorScheme.onSecondaryContainer
                        PracticeVerdict.PARTIAL -> MaterialTheme.colorScheme.onTertiaryContainer
                        PracticeVerdict.WRONG -> MaterialTheme.colorScheme.onErrorContainer
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = container,
                        contentColor = content,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = "AI 批改",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(text = question.feedback, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                if (question.referenceAnswer.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    LabeledText(label = "参考答案", value = question.referenceAnswer)
                }
                if (question.explanation.isNotBlank()) {
                    LabeledText(label = "解题要点", value = question.explanation)
                }
            } else {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = answer,
                    onValueChange = onAnswerChange,
                    label = { Text("写下你的解答过程") },
                    placeholder = { Text("尽量写出关键步骤，AI 会据此判断你是否真正掌握") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onSubmit,
                    enabled = answer.isNotBlank() && !submitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("AI 批改中…")
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_ai),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("提交给 AI 批改")
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictBadge(verdictName: String) {
    val verdict = PracticeVerdict.fromName(verdictName)
    val container: Color
    val content: Color
    when (verdict) {
        PracticeVerdict.CORRECT -> {
            container = MaterialTheme.colorScheme.secondaryContainer
            content = MaterialTheme.colorScheme.onSecondaryContainer
        }
        PracticeVerdict.PARTIAL -> {
            container = MaterialTheme.colorScheme.tertiaryContainer
            content = MaterialTheme.colorScheme.onTertiaryContainer
        }
        PracticeVerdict.WRONG -> {
            container = MaterialTheme.colorScheme.errorContainer
            content = MaterialTheme.colorScheme.onErrorContainer
        }
    }
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.small) {
        Text(
            text = verdict.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
