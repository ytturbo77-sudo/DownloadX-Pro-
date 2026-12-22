package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.util.Formatters
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.TelemetryLabelStyle

@Composable
fun NetworkThroughputChart(
    samples: List<Long>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val peak = samples.maxOrNull() ?: 0L
    val avg = if (samples.isNotEmpty()) samples.average().toLong() else 0L
    val scaleMax = peak.coerceAtLeast(1024L * 64L) // minimum 64 KB/s axis scale

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .testTag("throughput_chart_card")
            .border(1.dp, outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NETWORK THROUGHPUT",
                    style = TelemetryLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "AVG ${Formatters.formatSpeed(avg)}",
                        style = TelemetryLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "PEAK ${Formatters.formatSpeed(peak)}",
                        style = TelemetryLabelStyle.copy(fontWeight = FontWeight.Bold),
                        color = primary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
            ) {
                val w = size.width
                val h = size.height
                val gridColor = outline.copy(alpha = 0.35f)
                // Horizontal guide lines
                listOf(0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                    val y = h * frac
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                if (samples.size < 2) return@Canvas

                val stepX = w / (samples.size - 1).toFloat()
                val linePath = Path()
                val fillPath = Path()

                samples.forEachIndexed { idx, value ->
                    val x = idx * stepX
                    val ratio = (value.toFloat() / scaleMax.toFloat()).coerceIn(0f, 1f)
                    val y = h - (ratio * (h - 6.dp.toPx())) - 3.dp.toPx()
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, h)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(primary.copy(alpha = 0.28f), primary.copy(alpha = 0.02f))
                    )
                )
                drawPath(
                    path = linePath,
                    color = primary,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

@Composable
fun ActiveConnectionsCard(
    activeConnections: Map<Long, Int>,
    activeDomains: Map<String, Int>,
    maxPerDomain: Int,
    modifier: Modifier = Modifier,
) {
    if (activeConnections.isEmpty()) return
    val totalStreams = activeConnections.values.sum()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_connections_card")
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "LIVE CONNECTIONS",
                    style = TelemetryLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${activeConnections.size} tasks · $totalStreams streams",
                    style = TelemetryLabelStyle.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            activeDomains.entries.forEach { (domain, count) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = domain,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = "$count/$maxPerDomain",
                            style = TelemetryLabelStyle,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryAnalyticsCard(
    tasks: List<DownloadTask>,
    byCategory: Map<DownloadCategory, Long>,
    modifier: Modifier = Modifier,
) {
    if (tasks.isEmpty()) return
    val completed = tasks.count { it.status == DownloadStatus.COMPLETED }
    val verified = tasks.count { it.status == DownloadStatus.COMPLETED && it.signatureVerified == true }
    val successRate = ((completed.toFloat() / tasks.size.toFloat()) * 100f).toInt().coerceIn(0, 100)
    val totalCatBytes = byCategory.values.sum().coerceAtLeast(1L)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .testTag("history_analytics_card")
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "HISTORY ANALYTICS",
                    style = TelemetryLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$successRate% success · $verified verified",
                    style = TelemetryLabelStyle.copy(fontWeight = FontWeight.Bold),
                    color = StatusSuccess
                )
            }

            // Segmented proportional category bar
            if (byCategory.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    byCategory.entries.sortedByDescending { it.value }.forEach { (cat, bytes) ->
                        val weight = (bytes.toFloat() / totalCatBytes.toFloat()).coerceAtLeast(0.03f)
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .height(8.dp)
                                .background(categoryColor(cat))
                        )
                    }
                }
                val topCategories = byCategory.entries.sortedByDescending { it.value }.take(3)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    topCategories.forEach { (cat, bytes) ->
                        Text(
                            text = "${cat.name.replace("_", " ")} · ${Formatters.formatBytes(bytes)}",
                            style = TelemetryLabelStyle,
                            color = categoryColor(cat)
                        )
                    }
                }
            } else {
                LinearProgressIndicator(
                    progress = { successRate / 100f },
                    color = StatusSuccess,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }
    }
}
