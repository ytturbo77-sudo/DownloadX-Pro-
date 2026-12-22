package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.util.Formatters
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusViolet
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TelemetryLabelStyle

fun categoryIcon(category: DownloadCategory): ImageVector = when (category) {
    DownloadCategory.PDF_BOOKS -> Icons.Outlined.PictureAsPdf
    DownloadCategory.DOCUMENTS -> Icons.Outlined.Description
    DownloadCategory.VIDEOS -> Icons.Outlined.Videocam
    DownloadCategory.MUSIC -> Icons.Outlined.MusicNote
    DownloadCategory.IMAGES -> Icons.Outlined.Image
    DownloadCategory.ARCHIVES -> Icons.Outlined.Archive
    DownloadCategory.APPLICATIONS -> Icons.Outlined.Android
    DownloadCategory.OTHER -> Icons.Outlined.InsertDriveFile
}

fun categoryColor(category: DownloadCategory): Color = when (category) {
    DownloadCategory.PDF_BOOKS -> Color(0xFFEF4444)
    DownloadCategory.DOCUMENTS -> StatusInfo
    DownloadCategory.VIDEOS -> StatusViolet
    DownloadCategory.MUSIC -> Color(0xFFEC4899)
    DownloadCategory.IMAGES -> StatusSuccess
    DownloadCategory.ARCHIVES -> StatusWarning
    DownloadCategory.APPLICATIONS -> Color(0xFF22C55E)
    DownloadCategory.OTHER -> Color(0xFF94A3B8)
}

@Composable
fun statusLabel(status: DownloadStatus): String = stringResource(
    when (status) {
        DownloadStatus.QUEUED -> R.string.status_queued
        DownloadStatus.CONNECTING -> R.string.status_connecting
        DownloadStatus.DOWNLOADING -> R.string.status_downloading
        DownloadStatus.PAUSED -> R.string.status_paused
        DownloadStatus.VERIFYING -> R.string.status_verifying
        DownloadStatus.COMPLETED -> R.string.status_completed
        DownloadStatus.FAILED -> R.string.status_failed
        DownloadStatus.CANCELLED -> R.string.status_cancelled
        DownloadStatus.WAITING_WIFI -> R.string.status_waiting_wifi
    }
)

@Composable
fun statusColor(status: DownloadStatus): Color = when (status) {
    DownloadStatus.COMPLETED -> StatusSuccess
    DownloadStatus.DOWNLOADING, DownloadStatus.CONNECTING, DownloadStatus.VERIFYING -> MaterialTheme.colorScheme.primary
    DownloadStatus.PAUSED, DownloadStatus.WAITING_WIFI -> StatusWarning
    DownloadStatus.FAILED, DownloadStatus.CANCELLED -> StatusError
    DownloadStatus.QUEUED -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun DownloadTaskCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = categoryColor(task.category)
    val stateColor = statusColor(task.status)
    val progress by animateFloatAsState(
        targetValue = task.progress,
        animationSpec = spring(stiffness = 220f),
        label = "task_progress_${task.id}"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("download_card_${task.id}")
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .clickable { onDetails() },
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(task.category),
                        contentDescription = task.category.name,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.filename,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = task.sourceDomain.ifBlank { "HTTP" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (task.signatureVerified == true && task.status == DownloadStatus.COMPLETED) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = stringResource(R.string.downloads_signature_verified),
                                tint = StatusSuccess,
                                modifier = Modifier.size(14.dp)
                            )
                        } else if (task.signatureVerified == false && task.status == DownloadStatus.COMPLETED) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = stringResource(R.string.downloads_signature_mismatch),
                                tint = StatusWarning,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = stateColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = statusLabel(task.status),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = stateColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Animated Progress Bar
            if (task.status == DownloadStatus.CONNECTING || task.status == DownloadStatus.VERIFYING || (task.status == DownloadStatus.DOWNLOADING && task.totalBytes <= 0L)) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = stateColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    strokeCap = StrokeCap.Round
                )
            } else {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = stateColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    strokeCap = StrokeCap.Round
                )
            }

            Spacer(Modifier.height(8.dp))

            // Telemetry line
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val sizeSummary = if (task.totalBytes > 0L) {
                    "${Formatters.formatBytes(task.downloadedBytes)} / ${Formatters.formatBytes(task.totalBytes)}"
                } else {
                    Formatters.formatBytes(task.downloadedBytes)
                }
                Text(
                    text = sizeSummary,
                    style = TelemetryLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )

                val rightTelemetry = when (task.status) {
                    DownloadStatus.DOWNLOADING -> "${Formatters.formatSpeed(task.currentSpeed)} · ${Formatters.formatEta(task.etaSeconds)}"
                    DownloadStatus.COMPLETED -> Formatters.formatDate(task.completedAt ?: task.createdAt)
                    DownloadStatus.FAILED -> task.errorMessage?.take(28).orEmpty()
                    else -> if (task.supportsRange) "RANGE · ${task.segmentsCount}x" else Formatters.formatPercentage(progress)
                }
                Text(
                    text = rightTelemetry,
                    style = TelemetryLabelStyle,
                    color = if (task.status == DownloadStatus.FAILED) StatusError else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(4.dp))

            // Action row (48dp touch targets!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (task.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.CONNECTING, DownloadStatus.QUEUED, DownloadStatus.WAITING_WIFI -> {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier.testTag("pause_btn_${task.id}")
                        ) {
                            Icon(Icons.Outlined.Pause, contentDescription = stringResource(R.string.action_pause))
                        }
                        IconButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("cancel_btn_${task.id}")
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        IconButton(
                            onClick = onResume,
                            modifier = Modifier.testTag("resume_btn_${task.id}")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = stringResource(R.string.action_resume))
                        }
                        IconButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("cancel_btn_${task.id}")
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                    }
                    DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                        IconButton(
                            onClick = onResume,
                            modifier = Modifier.testTag("retry_btn_${task.id}")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_retry))
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        IconButton(
                            onClick = onOpen,
                            modifier = Modifier.testTag("open_btn_${task.id}")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = stringResource(R.string.action_open))
                        }
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier.testTag("share_btn_${task.id}")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share))
                        }
                    }
                    DownloadStatus.VERIFYING -> {}
                }
                IconButton(
                    onClick = onDetails,
                    modifier = Modifier.testTag("details_btn_${task.id}")
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.action_details))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_btn_${task.id}")
                ) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
