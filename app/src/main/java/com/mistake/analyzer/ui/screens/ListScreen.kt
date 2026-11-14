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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistake.analyzer.R
import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.Subject
import com.mistake.analyzer.ui.MistakeViewModel
import com.mistake.analyzer.ui.components.EmptyHint
import com.mistake.analyzer.ui.components.GroupedCard
import com.mistake.analyzer.ui.components.HairlineDivider
import com.mistake.analyzer.ui.components.IosFilterChip
import com.mistake.analyzer.ui.components.MistakeCard

/** 错题列表页：搜索、筛选与浏览。 */
@Composable
fun ListScreen(
    viewModel: MistakeViewModel,
    onOpenDetail: (Long) -> Unit
) {
    val records by viewModel.filteredRecords.collectAsStateWithLifecycle()
    val allRecords by viewModel.records.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val subjectFilter by viewModel.subjectFilter.collectAsStateWithLifecycle()
    val errorFilter by viewModel.errorTypeFilter.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        FilterBar(
            query = query,
            onQueryChange = viewModel::onQueryChange,
            subjectFilter = subjectFilter,
            onSubjectChange = viewModel::onSubjectFilterChange,
            errorFilter = errorFilter,
            onErrorChange = viewModel::onErrorTypeFilterChange,
            onClear = viewModel::clearFilters,
            hasFilter = query.isNotBlank() || subjectFilter != null || errorFilter != null
        )

        when {
            allRecords.isEmpty() -> EmptyHint(
                iconRes = R.drawable.ic_book,
                title = "还没有错题",
                description = "点击右下角的加号，记录你的第一道错题。"
            )

            records.isEmpty() -> EmptyHint(
                iconRes = R.drawable.ic_search,
                title = "没有符合条件的错题",
                description = "换一个关键词，或者清除筛选条件再试试。"
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp
                )
            ) {
                item {
                    Text(
                        text = "共 ${records.size} 道错题",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                    )
                }
                // 整片错题放进同一张白卡片，行间用发丝线分隔 —— iOS 分组列表的写法
                item {
                    GroupedCard {
                        Column {
                            records.forEachIndexed { index, record ->
                                MistakeCard(
                                    record = record,
                                    onClick = { onOpenDetail(record.id) }
                                )
                                if (index != records.lastIndex) {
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

@Composable
private fun FilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    subjectFilter: Subject?,
    onSubjectChange: (Subject?) -> Unit,
    errorFilter: ErrorType?,
    onErrorChange: (ErrorType?) -> Unit,
    onClear: () -> Unit,
    hasFilter: Boolean
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        // iOS 搜索框：浅灰填充、无边框、圆角
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = "搜索题目、答案、知识点或标签",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "清空搜索",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            textStyle = MaterialTheme.typography.bodyMedium,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary
            )
        )

        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            item { IosChip("全部学科", subjectFilter == null) { onSubjectChange(null) } }
            items(Subject.entries.toList()) { subject ->
                IosChip(subject.label, subjectFilter == subject) {
                    onSubjectChange(if (subjectFilter == subject) null else subject)
                }
            }
        }

        Spacer(Modifier.height(7.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            item { IosChip("全部错因", errorFilter == null) { onErrorChange(null) } }
            items(ErrorType.entries.toList()) { type ->
                IosChip(type.label, errorFilter == type) {
                    onErrorChange(if (errorFilter == type) null else type)
                }
            }
        }

        if (hasFilter) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onClear) { Text("清除筛选") }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * 本页的筛选标签，统一走公共的 [IosFilterChip]，避免两处样式走样。
 */
@Composable
private fun IosChip(label: String, selected: Boolean, onClick: () -> Unit) {
    IosFilterChip(label = label, selected = selected, onClick = onClick)
}
