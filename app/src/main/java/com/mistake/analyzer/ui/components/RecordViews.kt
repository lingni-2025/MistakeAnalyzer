package com.mistake.analyzer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistake.analyzer.R
import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.MasteryLevel
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.Subject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)

private val dateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd", Locale.CHINA)

fun formatDateTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dateTimeFormatter)

fun formatDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dateFormatter)

/** 学科标签。用系统蓝的浅色底，像 iOS 的彩色小标签。 */
@Composable
fun SubjectBadge(subject: Subject, modifier: Modifier = Modifier) {
    Badge(
        text = subject.label,
        container = MaterialTheme.colorScheme.primaryContainer,
        content = MaterialTheme.colorScheme.primary,
        modifier = modifier
    )
}

/** 错因标签。用中性灰，避免和学科标签抢注意力。 */
@Composable
fun ErrorTypeBadge(errorType: ErrorType, modifier: Modifier = Modifier) {
    Badge(
        text = errorType.label,
        container = MaterialTheme.colorScheme.surfaceVariant,
        content = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}

/** 掌握度标签。 */
@Composable
fun MasteryBadge(level: MasteryLevel, modifier: Modifier = Modifier) {
    val container: Color
    val content: Color
    when (level) {
        MasteryLevel.MASTERED -> {
            container = MaterialTheme.colorScheme.secondaryContainer
            content = MaterialTheme.colorScheme.secondary
        }
        MasteryLevel.LEARNING -> {
            container = MaterialTheme.colorScheme.tertiaryContainer
            content = MaterialTheme.colorScheme.tertiary
        }
        MasteryLevel.NEW -> {
            container = MaterialTheme.colorScheme.surfaceVariant
            content = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }
    Badge(text = level.label, container = container, content = content, modifier = modifier)
}

@Composable
private fun Badge(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/**
 * 错题列表行。
 *
 * 刻意不带自己的背景与投影：外层的 [GroupedCard] 提供白底，
 * 行与行之间由 [HairlineDivider] 分隔 —— 这是 iOS 列表的构成方式。
 * 右侧的 › 是 iOS 列表行的指示符，提示"点进去有详情"。
 */
@Composable
fun MistakeCard(
    record: MistakeRecord,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SubjectBadge(record.subject)
                Spacer(Modifier.width(5.dp))
                ErrorTypeBadge(record.errorType)
                Spacer(Modifier.weight(1f))
                if (record.masteryLevel != MasteryLevel.NEW) {
                    MasteryBadge(record.masteryLevel)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = formatDate(record.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(7.dp))
            Text(
                text = record.summary,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (record.knowledgePoint.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_book),
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = record.knowledgePoint,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (record.hasAiAnalysis) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ai),
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "已由 AI 分析",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Spacer(Modifier.width(6.dp))
        Text(
            text = "›",
            fontSize = 20.sp,
            color = MaterialTheme.colorScheme.outline
        )
    }
}
