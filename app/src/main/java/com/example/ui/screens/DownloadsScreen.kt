package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.util.Formatters
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadFilter
import com.example.domain.model.DownloadSortField
import com.example.domain.model.DownloadTask
import com.example.ui.DashboardMetrics
import com.example.ui.DownloadsUiFilterState
import com.example.ui.components.DownloadTaskCard
import com.example.ui.components.EmptyStatePanel
import com.example.ui.theme.TelemetryLabelStyle

@Composable
fun DownloadsScreen(
    tasks: List<DownloadTask>,
    metrics: DashboardMetrics,
    filterState: DownloadsUiFilterState,
    onUpdateFilter: ((DownloadsUiFilterState) -> DownloadsUiFilterState) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onRetryFailed: () -> Unit,
    onCancelAll: () -> Unit,
    onClearCompleted: () -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onOpenTask: (DownloadTask) -> Unit,
    onShareTask: (DownloadTask) -> Unit,
    onDeleteTask: (DownloadTask) -> Unit,
    onDetailsTask: (DownloadTask) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("downloads_screen")
    ) {
        // Header + Global Progress Dashboard
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.downloads_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPauseAll, modifier = Modifier.testTag("pause_all_btn")) {
                        Icon(Icons.Outlined.Pause, contentDescription = stringResource(R.string.action_pause_all))
                    }
                    IconButton(onClick = onResumeAll, modifier = Modifier.testTag("resume_all_btn")) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = stringResource(R.string.action_resume_all))
                    }
                    IconButton(onClick = onRetryFailed, modifier = Modifier.testTag("retry_failed_btn")) {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_retry_failed))
                    }
                    IconButton(onClick = onCancelAll, modifier = Modifier.testTag("cancel_all_btn")) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_cancel_all))
                    }
                    IconButton(onClick = onClearCompleted, modifier = Modifier.testTag("clear_completed_btn")) {
                        Icon(Icons.Outlined.ClearAll, contentDescription = stringResource(R.string.action_clear_completed))
                    }
                }
            }

            // Global Progress Bar Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${stringResource(R.string.downloads_global_progress)} (${metrics.activeCount} ${stringResource(R.string.home_active_tasks)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${Formatters.formatSpeed(metrics.totalSpeedBytesPerSec)} · ${Formatters.formatPercentage(metrics.globalProgress)}",
                            style = TelemetryLabelStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { metrics.globalProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        strokeCap = StrokeCap.Round
                    )
                }
            }

            // Search & Sort row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = filterState.query,
                    onValueChange = { q -> onUpdateFilter { it.copy(query = q) } },
                    placeholder = { Text(stringResource(R.string.downloads_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("downloads_search_input")
                )
                Box {
                    IconButton(
                        onClick = { sortMenuExpanded = true },
                        modifier = Modifier.testTag("downloads_sort_button")
                    ) {
                        Icon(Icons.Outlined.Sort, contentDescription = stringResource(R.string.downloads_sort_date))
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        DownloadSortField.entries.forEach { field ->
                            val label = when (field) {
                                DownloadSortField.DATE -> R.string.downloads_sort_date
                                DownloadSortField.NAME -> R.string.downloads_sort_name
                                DownloadSortField.SIZE -> R.string.downloads_sort_size
                                DownloadSortField.STATUS -> R.string.downloads_sort_status
                                DownloadSortField.TYPE -> R.string.downloads_sort_type
                            }
                            DropdownMenuItem(
                                text = {
                                    val dir = if (filterState.sortField == field) {
                                        if (filterState.sortAscending) " ↑" else " ↓"
                                    } else ""
                                    Text(stringResource(label) + dir)
                                },
                                onClick = {
                                    onUpdateFilter { current ->
                                        if (current.sortField == field) {
                                            current.copy(sortAscending = !current.sortAscending)
                                        } else {
                                            current.copy(sortField = field, sortAscending = false)
                                        }
                                    }
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            // Status Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DownloadFilter.entries.forEach { f ->
                    val labelRes = when (f) {
                        DownloadFilter.ALL -> R.string.downloads_filter_all
                        DownloadFilter.ACTIVE -> R.string.downloads_filter_active
                        DownloadFilter.QUEUED -> R.string.downloads_filter_queued
                        DownloadFilter.PAUSED -> R.string.downloads_filter_paused
                        DownloadFilter.COMPLETED -> R.string.downloads_filter_completed
                        DownloadFilter.FAILED -> R.string.downloads_filter_failed
                    }
                    FilterChip(
                        selected = filterState.filter == f,
                        onClick = { onUpdateFilter { it.copy(filter = f) } },
                        label = { Text(stringResource(labelRes)) }
                    )
                }
            }

            // Category Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filterState.category == null,
                    onClick = { onUpdateFilter { it.copy(category = null) } },
                    label = { Text(stringResource(R.string.cat_all)) }
                )
                DownloadCategory.entries.forEach { cat ->
                    val labelRes = when (cat) {
                        DownloadCategory.PDF_BOOKS -> R.string.cat_pdf
                        DownloadCategory.DOCUMENTS -> R.string.cat_documents
                        DownloadCategory.VIDEOS -> R.string.cat_videos
                        DownloadCategory.MUSIC -> R.string.cat_music
                        DownloadCategory.IMAGES -> R.string.cat_images
                        DownloadCategory.ARCHIVES -> R.string.cat_archives
                        DownloadCategory.APPLICATIONS -> R.string.cat_apps
                        DownloadCategory.OTHER -> R.string.cat_other
                    }
                    FilterChip(
                        selected = filterState.category == cat,
                        onClick = {
                            onUpdateFilter { cur ->
                                cur.copy(category = if (cur.category == cat) null else cat)
                            }
                        },
                        label = { Text(stringResource(labelRes)) }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (tasks.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Outlined.CloudDownload,
                        title = stringResource(R.string.downloads_empty_title),
                        body = stringResource(R.string.downloads_empty_body)
                    )
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    DownloadTaskCard(
                        task = task,
                        onPause = { onPause(task.id) },
                        onResume = { onResume(task.id) },
                        onCancel = { onCancel(task.id) },
                        onOpen = { onOpenTask(task) },
                        onShare = { onShareTask(task) },
                        onDelete = { onDeleteTask(task) },
                        onDetails = { onDetailsTask(task) }
                    )
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
