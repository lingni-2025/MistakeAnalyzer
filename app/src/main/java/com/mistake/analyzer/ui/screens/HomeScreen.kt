package com.mistake.analyzer.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistake.analyzer.R
import com.mistake.analyzer.domain.AdviceEngine
import com.mistake.analyzer.domain.StatsCalculator
import com.mistake.analyzer.ui.MistakeViewModel
import com.mistake.analyzer.ui.components.EmptyHint
import com.mistake.analyzer.ui.components.GroupedCard
import com.mistake.analyzer.ui.components.HairlineDivider
import com.mistake.analyzer.ui.components.MistakeCard
import com.mistake.analyzer.ui.components.SectionCard
import com.mistake.analyzer.ui.components.StatTile

/** 概览页：关键指标 + 错因分析建议 + 最近错题。 */
@Composable
fun HomeScreen(
    viewModel: MistakeViewModel,
    onOpenDetail: (Long) -> Unit,
    onOpenList: () -> Unit
) {
    val records by viewModel.records.collectAsStateWithLifecycle()
    val insights = remember(records) { AdviceEngine.analyze(records) }
    val weekCount = remember(records) { StatsCalculator.countInLastDays(records, 7) }
    val subjectCount = remember(records) { StatsCalculator.subjectCount(records) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard(title = "错题概览") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatTile(
                        value = records.size.toString(),
                        label = "累计错题",
                        modifier = Modifier.weight(1f)
                    )
                    StatDivider()
                    StatTile(
                        value = weekCount.toString(),
                        label = "近 7 天新增",
                        modifier = Modifier.weight(1f)
                    )
                    StatDivider()
                    StatTile(
                        value = subjectCount.toString(),
                        label = "涉及学科",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            SectionCard(title = "错因分析", iconRes = R.drawable.ic_lightbulb) {
                Column {
                    insights.forEachIndexed { index, insight ->
                        InsightRow(insight)
                        if (index != insights.lastIndex) HairlineDivider(startIndent = 0.dp)
                    }
                }
            }
        }

        item {
            // 这里不用 SectionCard：它的内边距会和列表行自己的内边距叠加，
            // 让行缩进变成双份。标题与卡片分开拼，缩进才和错题本页一致。
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "最近错题",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (records.isNotEmpty()) {
                        TextButton(onClick = onOpenList) { Text("查看全部") }
                    }
                }

                GroupedCard {
                    if (records.isEmpty()) {
                        EmptyHint(
                            iconRes = R.drawable.ic_book,
                            title = "错题本还是空的",
                            description = "点击右下角的加号，记录第一道错题。录入几道之后，这里会自动给出错因分析。"
                        )
                    } else {
                        val recent = records.take(4)
                        Column {
                            recent.forEachIndexed { index, record ->
                                MistakeCard(
                                    record = record,
                                    onClick = { onOpenDetail(record.id) }
                                )
                                if (index != recent.lastIndex) {
                                    HairlineDivider(startIndent = 16.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 三个指标之间的竖分隔线，iOS 统计条常见写法。 */
@Composable
private fun StatDivider() {
    Box(
        Modifier
            .width(Dp.Hairline)
            .height(30.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

/**
 * 一条错因建议。
 *
 * 用彩色图标标识级别即可，不再为每条建议套一层有色卡片 ——
 * 卡片套卡片会让整页失去层次，也让"白卡片"这个基准失效。
 */
@Composable
private fun InsightRow(insight: AdviceEngine.Insight) {
    val accent = when (insight.level) {
        AdviceEngine.Level.HIGH -> MaterialTheme.colorScheme.error
        AdviceEngine.Level.MEDIUM -> MaterialTheme.colorScheme.tertiary
        AdviceEngine.Level.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_lightbulb),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = accent
        )
        Spacer(Modifier.width(9.dp))
        Column {
            Text(
                text = insight.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = insight.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
