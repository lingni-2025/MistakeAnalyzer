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
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistake.analyzer.R
import com.mistake.analyzer.data.MasteryLevel
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.domain.StatsCalculator
import com.mistake.analyzer.ui.MistakeViewModel
import com.mistake.analyzer.ui.components.ChartLegend
import com.mistake.analyzer.ui.components.ChartSlice
import com.mistake.analyzer.ui.components.DonutChart
import com.mistake.analyzer.ui.components.IosFilterChip
import com.mistake.analyzer.ui.components.EmptyHint
import com.mistake.analyzer.ui.components.HorizontalBarChart
import com.mistake.analyzer.ui.components.SectionCard
import com.mistake.analyzer.ui.components.StatTile
import com.mistake.analyzer.ui.components.TrendLineChart
import com.mistake.analyzer.ui.components.paletteColor
import kotlin.math.roundToInt

/** 统计页：学科分布、错因分布、时间趋势、高频知识点与掌握度报告。 */
@Composable
fun StatsScreen(viewModel: MistakeViewModel) {
    val records by viewModel.records.collectAsStateWithLifecycle()

    if (records.isEmpty()) {
        EmptyHint(
            iconRes = R.drawable.ic_stats,
            title = "还没有可统计的数据",
            description = "录入几道错题后，这里会展示学科分布、错因分布、时间趋势与掌握度。"
        )
    } else {
        StatsContent(records)
    }
}

@Composable
private fun StatsContent(records: List<MistakeRecord>) {
    var daily by remember { mutableStateOf(true) }

    val subjectSlices = remember(records) {
        StatsCalculator.bySubject(records).mapIndexed { index, slice ->
            ChartSlice(slice.label, slice.count, paletteColor(index))
        }
    }
    val errorSlices = remember(records) {
        StatsCalculator.byErrorType(records).mapIndexed { index, slice ->
            ChartSlice(slice.label, slice.count, paletteColor(index))
        }
    }
    val knowledgeSlices = remember(records) {
        StatsCalculator.byKnowledgePoint(records, limit = 8).mapIndexed { index, slice ->
            ChartSlice(slice.label, slice.count, paletteColor(index))
        }
    }
    val masterySlices = remember(records) {
        StatsCalculator.byMastery(records).map { slice ->
            ChartSlice(slice.label, slice.count, masteryColor(slice.label))
        }
    }
    val masteredSlices = remember(records) {
        StatsCalculator.masteredBySubject(records).mapIndexed { index, slice ->
            ChartSlice(slice.label, slice.count, paletteColor(index))
        }
    }
    val trendPoints = remember(records, daily) {
        if (daily) {
            StatsCalculator.dailyTrend(records, days = 14)
        } else {
            StatsCalculator.weeklyTrend(records, weeks = 8)
        }
    }

    val weekCount = remember(records) { StatsCalculator.countInLastDays(records, 7) }
    val masteredCount = remember(records) { StatsCalculator.masteredCount(records) }
    val practicedCount = remember(records) { StatsCalculator.practicedCount(records) }
    val accuracy = remember(records) { StatsCalculator.practiceAccuracy(records) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard(title = "统计概览") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatTile(
                        value = records.size.toString(),
                        label = "总错题",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        value = weekCount.toString(),
                        label = "近 7 天",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        value = subjectSlices.size.toString(),
                        label = "学科数",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            SectionCard(title = "掌握度报告", iconRes = R.drawable.ic_quiz) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DonutChart(
                        slices = masterySlices,
                        centerValue = masteredCount.toString(),
                        centerLabel = "已掌握",
                        modifier = Modifier.size(140.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    ChartLegend(slices = masterySlices, modifier = Modifier.weight(1f))
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatTile(
                        value = "$practicedCount/${records.size}",
                        label = "已开始练习"
                    )
                    StatTile(
                        value = accuracy?.let { "${(it * 100).roundToInt()}%" } ?: "—",
                        label = "练习正确率",
                        accent = MaterialTheme.colorScheme.secondary
                    )
                    StatTile(
                        value = "${records.sumOf { it.totalAttempts }}",
                        label = "累计作答",
                        accent = MaterialTheme.colorScheme.tertiary
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (practicedCount == 0) {
                        "还没有练习记录。到任意错题详情页点「生成相似题」，做几道题就能看到掌握度变化。"
                    } else {
                        "连续答对 ${MasteryLevel.MASTERED_STREAK} 次即判定为「已掌握」；" +
                            "出现未完全正确的作答会重置连续计数。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (masteredSlices.isNotEmpty()) {
            item {
                SectionCard(title = "已掌握错题的学科分布", iconRes = R.drawable.ic_trending) {
                    HorizontalBarChart(slices = masteredSlices, labelWidth = 64.dp)
                }
            }
        }

        item {
            SectionCard(title = "学科分布", iconRes = R.drawable.ic_book) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DonutChart(
                        slices = subjectSlices,
                        centerValue = records.size.toString(),
                        centerLabel = "总错题",
                        modifier = Modifier.size(140.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    ChartLegend(slices = subjectSlices, modifier = Modifier.weight(1f))
                }
            }
        }

        item {
            SectionCard(title = "错因分布", iconRes = R.drawable.ic_lightbulb) {
                HorizontalBarChart(slices = errorSlices, labelWidth = 64.dp)
            }
        }

        item {
            SectionCard(
                title = "时间趋势",
                iconRes = R.drawable.ic_trending,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        IosFilterChip(
                            label = "按天",
                            selected = daily,
                            onClick = { daily = true }
                        )
                        IosFilterChip(
                            label = "按周",
                            selected = !daily,
                            onClick = { daily = false }
                        )
                    }
                }
            ) {
                Column {
                    Text(
                        text = if (daily) "最近 14 天每日新增错题数" else "最近 8 周每周新增错题数",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    TrendLineChart(points = trendPoints)
                }
            }
        }

        if (knowledgeSlices.isNotEmpty()) {
            item {
                SectionCard(title = "高频知识点", iconRes = R.drawable.ic_filter) {
                    HorizontalBarChart(slices = knowledgeSlices, labelWidth = 96.dp)
                }
            }
        }
    }
}

/** 掌握度用固定语义色，便于一眼区分。 */
private fun masteryColor(label: String): Color = when (label) {
    MasteryLevel.MASTERED.label -> Color(0xFF00897B)
    MasteryLevel.LEARNING.label -> Color(0xFFF57C00)
    else -> Color(0xFF9E9E9E)
}
