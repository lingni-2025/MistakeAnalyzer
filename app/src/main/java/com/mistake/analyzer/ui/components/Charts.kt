package com.mistake.analyzer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mistake.analyzer.domain.TrendPoint

/** 图表中的一段数据。 */
data class ChartSlice(val label: String, val value: Int, val color: Color)

/** 图表配色，按顺序循环取用。采用 iOS 系统色板，与整体视觉一致。 */
val ChartPalette: List<Color> = listOf(
    Color(0xFF007AFF),
    Color(0xFF34C759),
    Color(0xFFFF9500),
    Color(0xFFFF3B30),
    Color(0xFFAF52DE),
    Color(0xFF5AC8FA),
    Color(0xFF5856D6),
    Color(0xFFFF2D55),
    Color(0xFFA2845E),
    Color(0xFF8E8E93)
)

fun paletteColor(index: Int): Color = ChartPalette[index % ChartPalette.size]

/** 环形图。中心可放置总计文本。 */
@Composable
fun DonutChart(
    slices: List<ChartSlice>,
    centerValue: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 26.dp
) {
    val total = slices.sumOf { it.value }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val diameter = minOf(size.width, size.height) - stroke
            if (diameter <= 0f) return@Canvas
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)

            if (total <= 0) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke)
                )
                return@Canvas
            }

            var startAngle = -90f
            slices.forEach { slice ->
                val sweep = slice.value.toFloat() / total * 360f
                // 相邻扇区间留 2 度缝隙，视觉上更清晰
                val drawn = (sweep - 2f).coerceAtLeast(0.6f)
                drawArc(
                    color = slice.color,
                    startAngle = startAngle,
                    sweepAngle = drawn,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke)
                )
                startAngle += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerValue,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 环形图右侧或下方的图例。 */
@Composable
fun ChartLegend(
    slices: List<ChartSlice>,
    modifier: Modifier = Modifier,
    showValue: Boolean = true
) {
    val total = slices.sumOf { it.value }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        slices.forEach { slice ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(slice.color)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = slice.label,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (showValue) {
                    val percent = if (total > 0) slice.value * 100 / total else 0
                    Text(
                        text = "${slice.value} · $percent%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** 横向条形图，适合展示分类排行。 */
@Composable
fun HorizontalBarChart(
    slices: List<ChartSlice>,
    modifier: Modifier = Modifier,
    labelWidth: Dp = 76.dp
) {
    val maxValue = slices.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        slices.forEach { slice ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = slice.label,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(labelWidth)
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    val fraction = (slice.value.toFloat() / maxValue).coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(8.dp))
                                .background(slice.color)
                        )
                    }
                }
                Text(
                    text = slice.value.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .width(40.dp)
                        .padding(start = 8.dp)
                )
            }
        }
    }
}

/** 折线趋势图，X 轴标签仅显示首、中、尾三个，避免拥挤。 */
@Composable
fun TrendLineChart(
    points: List<TrendPoint>,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.primary
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val maxValue = (points.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            if (points.isEmpty()) return@Canvas
            val paddingX = 6.dp.toPx()
            val paddingTop = 10.dp.toPx()
            val usableWidth = size.width - paddingX * 2
            val usableHeight = size.height - paddingTop
            val stepX = if (points.size > 1) usableWidth / (points.size - 1) else 0f

            // 三条水平参考线
            for (i in 0..2) {
                val y = paddingTop + usableHeight * i / 2f
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }

            fun pointAt(index: Int): Offset {
                val x = paddingX + stepX * index
                val ratio = points[index].count.toFloat() / maxValue
                val y = paddingTop + usableHeight * (1f - ratio)
                return Offset(x, y)
            }

            val path = Path()
            points.indices.forEach { index ->
                val offset = pointAt(index)
                if (index == 0) path.moveTo(offset.x, offset.y) else path.lineTo(offset.x, offset.y)
            }
            if (points.size > 1) {
                drawPath(
                    path = path,
                    color = lineColor,
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
            points.indices.forEach { index ->
                drawCircle(
                    color = lineColor,
                    radius = 3.dp.toPx(),
                    center = pointAt(index)
                )
            }
        }
        if (points.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TrendAxisLabel(points.first().label)
                if (points.size > 2) TrendAxisLabel(points[points.size / 2].label)
                if (points.size > 1) TrendAxisLabel(points.last().label)
            }
        }
    }
}

@Composable
private fun TrendAxisLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
