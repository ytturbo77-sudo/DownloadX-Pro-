package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.util.Formatters
import com.example.ui.DashboardMetrics
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.TelemetryLabelStyle
import com.example.ui.theme.TelemetryValueStyle

@Composable
fun SpeedTelemetryHero(
    metrics: DashboardMetrics,
    isOnline: Boolean,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val outline = MaterialTheme.colorScheme.outline
    val animatedProgress by animateFloatAsState(
        targetValue = metrics.globalProgress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 180f),
        label = "global_progress"
    )

    val usedStorage = (metrics.storageStats.totalDeviceBytes - metrics.storageStats.availableDeviceBytes)
        .coerceAtLeast(0L)
    val storageRatio = if (metrics.storageStats.totalDeviceBytes > 0L) {
        (usedStorage.toFloat() / metrics.storageStats.totalDeviceBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainer,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
            )
            .border(1.dp, outline.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Precision Arc Telemetry Gauge
            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(92.dp)) {
                    val strokeWidth = 8.dp.toPx()
                    val inset = strokeWidth / 2f + 2.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = Offset(inset, inset)

                    drawArc(
                        color = surfaceHigh,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    val sweep = (if (metrics.activeCount > 0) animatedProgress else storageRatio) * 270f
                    if (sweep > 1f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(primary.copy(alpha = 0.5f), primary, primary)
                            ),
                            startAngle = 135f,
                            sweepAngle = sweep.coerceAtLeast(4f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (metrics.activeCount > 0) {
                            Formatters.formatPercentage(animatedProgress)
                        } else {
                            "${metrics.completedCount}"
                        },
                        style = TelemetryValueStyle.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (metrics.activeCount > 0) {
                            stringResource(R.string.home_active_tasks)
                        } else {
                            stringResource(R.string.home_completed_tasks)
                        },
                        style = TelemetryLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isOnline) StatusSuccess else MaterialTheme.colorScheme.error)
                    )
                    Text(
                        text = stringResource(R.string.home_live_speed).uppercase(),
                        style = TelemetryLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = Formatters.formatSpeed(metrics.totalSpeedBytesPerSec),
                    style = TelemetryValueStyle,
                    color = primary,
                    maxLines = 1
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MiniTelemetryStat(
                        label = stringResource(R.string.home_total_downloaded),
                        value = Formatters.formatBytes(metrics.storageStats.downloadedBytes)
                    )
                    MiniTelemetryStat(
                        label = stringResource(R.string.home_available_storage),
                        value = Formatters.formatBytes(metrics.storageStats.availableDeviceBytes)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniTelemetryStat(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = TelemetryLabelStyle.copy(
                fontWeight = FontWeight.Bold,
                fontSize = MaterialTheme.typography.bodyMedium.fontSize
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
