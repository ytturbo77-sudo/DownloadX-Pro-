package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.util.Formatters
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.domain.model.StorageStats
import com.example.pdf.PdfInfo
import com.example.pdf.PdfMetadataReader
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.categoryColor
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TelemetryLabelStyle
import java.io.File

@Composable
fun LibraryScreen(
    allTasks: List<DownloadTask>,
    storageStats: StorageStats,
    onOpenTask: (DownloadTask) -> Unit,
    onShareTask: (DownloadTask) -> Unit,
    onExportTask: (DownloadTask) -> Unit,
    onDeleteTask: (DownloadTask) -> Unit,
    onDeleteBatch: (List<DownloadTask>, Boolean) -> Unit,
    onUpdateFolder: (Long, String) -> Unit,
    onMoveBatchToFolder: (Collection<Long>, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pdfTasks = remember(allTasks) {
        allTasks.filter {
            it.status == DownloadStatus.COMPLETED &&
                (it.category == DownloadCategory.PDF_BOOKS || it.filename.endsWith(".pdf", ignoreCase = true))
        }
    }
    val folders = remember(pdfTasks) {
        pdfTasks.map { it.folderName }.filter { it.isNotBlank() }.distinct().sorted()
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var sortByName by remember { mutableStateOf(false) }
    var folderEditTask by remember { mutableStateOf<DownloadTask?>(null) }
    var showBatchFolderDialog by remember { mutableStateOf(false) }
    var showStorageReport by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }

    val filteredPdfs = remember(pdfTasks, searchQuery, selectedFolder, sortByName) {
        val list = pdfTasks.filter { task ->
            val qMatch = searchQuery.isBlank() || task.filename.contains(searchQuery, ignoreCase = true)
            val fMatch = selectedFolder == null || task.folderName == selectedFolder
            qMatch && fMatch
        }
        if (sortByName) list.sortedBy { it.filename.lowercase() }
        else list.sortedByDescending { it.completedAt ?: it.createdAt }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("library_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedIds.isEmpty()) stringResource(R.string.library_title)
                    else "${selectedIds.size} selected",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectedIds.isNotEmpty()) {
                        TextButton(onClick = {
                            selectedIds = if (selectedIds.size == filteredPdfs.size) emptySet()
                            else filteredPdfs.map { it.id }.toSet()
                        }) {
                            Text(if (selectedIds.size == filteredPdfs.size) "None" else "All")
                        }
                        IconButton(onClick = { showBatchFolderDialog = true }) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Move selected to folder")
                        }
                        IconButton(onClick = {
                            val chosen = filteredPdfs.filter { it.id in selectedIds }
                            onDeleteBatch(chosen, true)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete selected")
                        }
                    }
                    IconButton(
                        onClick = { showStorageReport = true },
                        modifier = Modifier.testTag("storage_report_button")
                    ) {
                        Icon(Icons.Outlined.Storage, contentDescription = stringResource(R.string.library_storage_report))
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.library_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFolder == null,
                    onClick = { selectedFolder = null },
                    label = { Text(stringResource(R.string.library_all_folders)) }
                )
                folders.forEach { folder ->
                    FilterChip(
                        selected = selectedFolder == folder,
                        onClick = { selectedFolder = if (selectedFolder == folder) null else folder },
                        label = { Text(folder) }
                    )
                }
                FilterChip(
                    selected = sortByName,
                    onClick = { sortByName = !sortByName },
                    label = { Text(stringResource(if (sortByName) R.string.downloads_sort_name else R.string.downloads_sort_date)) }
                )
                if (filteredPdfs.isNotEmpty()) {
                    FilterChip(
                        selected = selectedIds.isNotEmpty(),
                        onClick = {
                            selectedIds = if (selectedIds.isEmpty()) filteredPdfs.map { it.id }.toSet()
                            else emptySet()
                        },
                        label = { Text("Batch Select") }
                    )
                }
            }
        }

        if (filteredPdfs.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Outlined.MenuBook,
                title = stringResource(R.string.library_empty_title),
                body = stringResource(R.string.library_empty_body)
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredPdfs, key = { it.id }) { task ->
                    val isSelected = task.id in selectedIds
                    PdfLibraryCard(
                        task = task,
                        selected = isSelected,
                        onOpen = {
                            if (selectedIds.isNotEmpty()) {
                                selectedIds = if (isSelected) selectedIds - task.id else selectedIds + task.id
                            } else {
                                onOpenTask(task)
                            }
                        },
                        onShare = { onShareTask(task) },
                        onExport = { onExportTask(task) },
                        onAssignFolder = { folderEditTask = task },
                        onDelete = { onDeleteTask(task) }
                    )
                }
            }
        }
    }

    if (showBatchFolderDialog) {
        var folderInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBatchFolderDialog = false },
            title = { Text("Move ${selectedIds.size} PDFs to Folder") },
            text = {
                OutlinedTextField(
                    value = folderInput,
                    onValueChange = { folderInput = it },
                    label = { Text(stringResource(R.string.library_folder_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onMoveBatchToFolder(selectedIds, folderInput)
                    selectedIds = emptySet()
                    showBatchFolderDialog = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchFolderDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    folderEditTask?.let { task ->
        var folderInput by remember(task.id) { mutableStateOf(task.folderName) }
        AlertDialog(
            onDismissRequest = { folderEditTask = null },
            title = { Text(stringResource(R.string.library_move_to_folder)) },
            text = {
                OutlinedTextField(
                    value = folderInput,
                    onValueChange = { folderInput = it },
                    label = { Text(stringResource(R.string.library_folder_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateFolder(task.id, folderInput)
                    folderEditTask = null
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { folderEditTask = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showStorageReport) {
        AlertDialog(
            onDismissRequest = { showStorageReport = false },
            title = { Text(stringResource(R.string.library_storage_report)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${stringResource(R.string.home_total_downloaded)}: ${Formatters.formatBytes(storageStats.downloadedBytes)}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "${stringResource(R.string.home_available_storage)}: ${Formatters.formatBytes(storageStats.availableDeviceBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val total = storageStats.downloadedBytes.coerceAtLeast(1L)
                    storageStats.byCategory.entries.sortedByDescending { it.value }.forEach { (cat, bytes) ->
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(cat.name, style = MaterialTheme.typography.bodySmall)
                                Text(Formatters.formatBytes(bytes), style = TelemetryLabelStyle)
                            }
                            LinearProgressIndicator(
                                progress = { (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                color = categoryColor(cat),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    val dupCount = storageStats.duplicateGroups.sumOf { it.size - 1 }
                    Text(
                        text = if (dupCount == 0) stringResource(R.string.library_no_duplicates)
                        else "$dupCount duplicate file(s) detected by SHA-256",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (dupCount == 0) StatusSuccess else StatusWarning
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showStorageReport = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun PdfLibraryCard(
    task: DownloadTask,
    selected: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onAssignFolder: () -> Unit,
    onDelete: () -> Unit,
) {
    var thumbnail by remember(task.destination) { mutableStateOf<Bitmap?>(null) }
    var info by remember(task.destination) { mutableStateOf<PdfInfo?>(null) }

    LaunchedEffect(task.destination) {
        val file = File(task.destination)
        if (file.exists()) {
            info = PdfMetadataReader.readInfo(file)
            thumbnail = PdfMetadataReader.renderThumbnail(file, pageIndex = 0, targetWidth = 160)
        }
    }

    val borderColor = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(if (selected) 2.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable { onOpen() }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(74.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumbnail
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = task.filename,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = null,
                        tint = categoryColor(DownloadCategory.PDF_BOOKS),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.filename,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val pagesLabel = info?.let { "${it.pageCount} ${stringResource(R.string.library_pages)} · " }.orEmpty()
                Text(
                    text = "$pagesLabel${Formatters.formatBytes(task.totalBytes)}",
                    style = TelemetryLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (task.folderName.isNotBlank()) {
                    Text(
                        text = task.folderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onOpen) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = stringResource(R.string.action_open))
                    }
                    IconButton(onClick = onAssignFolder) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = stringResource(R.string.library_move_to_folder))
                    }
                    IconButton(onClick = onExport) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = stringResource(R.string.action_export))
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.action_delete))
                    }
                }
            }
        }
    }
}
