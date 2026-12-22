package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DownloadXApp
import com.example.core.security.UrlValidator
import com.example.domain.model.AppSettings
import com.example.domain.model.BrowserBookmark
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadFilter
import com.example.domain.model.DownloadPriority
import com.example.domain.model.DownloadSortField
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.domain.model.StorageStats
import com.example.download.EnqueueResult
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class DashboardMetrics(
    val totalCount: Int = 0,
    val activeCount: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val totalSpeedBytesPerSec: Long = 0L,
    val globalProgress: Float = 0f,
    val storageStats: StorageStats = StorageStats(),
)

data class DownloadsUiFilterState(
    val query: String = "",
    val filter: DownloadFilter = DownloadFilter.ALL,
    val category: DownloadCategory? = null,
    val sortField: DownloadSortField = DownloadSortField.DATE,
    val sortAscending: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as DownloadXApp).container
    private val repository = container.downloadRepository
    private val bookmarkRepository = container.bookmarkRepository
    private val queueManager = container.downloadQueueManager
    val storageManager = container.storageManager
    val settingsDataStore = container.settingsDataStore
    val notificationHelper = container.notificationHelper
    val driveExportModule = container.driveExportModule

    val settings: StateFlow<AppSettings> = settingsDataStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val allTasks: StateFlow<List<DownloadTask>> = repository.allTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarks: StateFlow<List<BrowserBookmark>> = bookmarkRepository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _filterState = MutableStateFlow(DownloadsUiFilterState())
    val filterState: StateFlow<DownloadsUiFilterState> = _filterState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val isOnline: StateFlow<Boolean> = container.networkMonitor.state
        .map { it.isConnected }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val throughputHistory: StateFlow<List<Long>> = queueManager.throughputHistory
    val activeConnections: StateFlow<Map<Long, Int>> = queueManager.activeConnections
    val activeDomains: StateFlow<Map<String, Int>> = queueManager.activeDomains

    val dashboardMetrics: StateFlow<DashboardMetrics> = allTasks.map { tasks ->
        val active = tasks.filter { it.status.isActive }
        val completed = tasks.filter { it.status == DownloadStatus.COMPLETED }
        val failed = tasks.filter { it.status == DownloadStatus.FAILED }
        val totalSpeed = active.sumOf { it.currentSpeed }

        val knownActiveBytes = active.filter { it.totalBytes > 0L }.sumOf { it.totalBytes }
        val downloadedActiveBytes = active.filter { it.totalBytes > 0L }.sumOf { it.downloadedBytes }
        val globalProgress = if (knownActiveBytes > 0L) {
            (downloadedActiveBytes.toFloat() / knownActiveBytes.toFloat()).coerceIn(0f, 1f)
        } else if (active.isEmpty() && completed.isNotEmpty()) {
            1f
        } else {
            0f
        }

        DashboardMetrics(
            totalCount = tasks.size,
            activeCount = active.size,
            completedCount = completed.size,
            failedCount = failed.size,
            totalSpeedBytesPerSec = totalSpeed,
            globalProgress = globalProgress,
            storageStats = storageManager.computeStorageStats(tasks)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardMetrics())

    val filteredTasks: StateFlow<List<DownloadTask>> = combine(allTasks, _filterState) { tasks, f ->
        val query = f.query.trim().lowercase()
        val matched = tasks.filter { task ->
            val matchesQuery = query.isEmpty() ||
                task.filename.lowercase().contains(query) ||
                task.sourceDomain.lowercase().contains(query) ||
                task.url.lowercase().contains(query)
            val matchesFilter = when (f.filter) {
                DownloadFilter.ALL -> true
                DownloadFilter.ACTIVE -> task.status.isActive
                DownloadFilter.QUEUED -> task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.WAITING_WIFI
                DownloadFilter.PAUSED -> task.status == DownloadStatus.PAUSED
                DownloadFilter.COMPLETED -> task.status == DownloadStatus.COMPLETED
                DownloadFilter.FAILED -> task.status == DownloadStatus.FAILED || task.status == DownloadStatus.CANCELLED
            }
            val matchesCategory = f.category == null || task.category == f.category
            matchesQuery && matchesFilter && matchesCategory
        }
        val sorted = when (f.sortField) {
            DownloadSortField.DATE -> matched.sortedByDescending { it.createdAt }
            DownloadSortField.NAME -> matched.sortedBy { it.filename.lowercase() }
            DownloadSortField.SIZE -> matched.sortedByDescending { it.totalBytes.coerceAtLeast(it.downloadedBytes) }
            DownloadSortField.STATUS -> matched.sortedBy { it.status.ordinal }
            DownloadSortField.TYPE -> matched.sortedBy { it.category.ordinal }
        }
        if (f.sortAscending) sorted.reversed() else sorted
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun enqueueUrl(rawUrl: String, fromBrowser: Boolean = false) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            when (val result = queueManager.enqueueUrl(rawUrl, blockPrivateIps = fromBrowser || true)) {
                is EnqueueResult.Queued -> {
                    if (result.duplicateWarning) {
                        _snackbarMessages.emit(ctx.getString(R.string.home_duplicate_detected))
                    } else {
                        _snackbarMessages.emit(ctx.getString(R.string.home_download_queued))
                    }
                }
                is EnqueueResult.Rejected -> {
                    val msg = if (result.isPrivateHost) {
                        ctx.getString(R.string.home_private_ip_blocked)
                    } else {
                        ctx.getString(R.string.home_invalid_url)
                    }
                    _snackbarMessages.emit(msg)
                }
            }
        }
    }

    fun enqueueBatch(rawText: String) {
        val urls = UrlValidator.extractUrls(rawText)
            .ifEmpty { rawText.lines().map { it.trim() }.filter { it.isNotEmpty() } }
        if (urls.isEmpty()) return
        viewModelScope.launch {
            var added = 0
            urls.forEach { line ->
                val result = queueManager.enqueueUrl(line)
                if (result is EnqueueResult.Queued) added++
            }
            _snackbarMessages.emit("Queued $added / ${urls.size} links")
        }
    }

    fun pause(taskId: Long) = queueManager.pause(taskId)
    fun resume(taskId: Long) = queueManager.resume(taskId)
    fun cancel(taskId: Long) = queueManager.cancel(taskId)
    fun restart(taskId: Long) = queueManager.restart(taskId)
    fun pauseAll() = queueManager.pauseAll()
    fun resumeAll() = queueManager.resumeAll()
    fun retryFailed() = queueManager.retryFailed()
    fun cancelAll() = queueManager.cancelAll()
    fun deleteTask(task: DownloadTask, deleteLocalFile: Boolean) = queueManager.deleteTask(task, deleteLocalFile)
    fun deleteTasks(tasks: List<DownloadTask>, deleteLocalFiles: Boolean) = queueManager.deleteTasks(tasks, deleteLocalFiles)
    fun moveTasksToFolder(taskIds: Collection<Long>, folderName: String) = queueManager.moveTasksToFolder(taskIds, folderName)

    fun clearCompleted() {
        viewModelScope.launch { repository.deleteAllCompleted() }
    }

    fun updateTaskFolder(taskId: Long, folderName: String) {
        viewModelScope.launch { repository.updateFolder(taskId, folderName.trim()) }
    }

    fun adjustQueuePriority(task: DownloadTask, moveUp: Boolean) {
        viewModelScope.launch {
            val delta = if (moveUp) 10 else -10
            val nextPriority = when {
                moveUp && task.priority == DownloadPriority.LOW -> DownloadPriority.NORMAL
                moveUp && task.priority == DownloadPriority.NORMAL -> DownloadPriority.HIGH
                !moveUp && task.priority == DownloadPriority.HIGH -> DownloadPriority.NORMAL
                !moveUp && task.priority == DownloadPriority.NORMAL -> DownloadPriority.LOW
                else -> task.priority
            }
            repository.updatePriorityAndOrder(task.id, nextPriority, task.queueOrder + delta)
        }
    }

    fun verifyTask(taskId: Long) {
        viewModelScope.launch {
            val ok = queueManager.verifyTaskFile(taskId)
            val ctx = getApplication<Application>()
            _snackbarMessages.emit(
                if (ok) ctx.getString(R.string.downloads_signature_verified)
                else ctx.getString(R.string.downloads_signature_mismatch)
            )
        }
    }

    fun updateFilter(transform: (DownloadsUiFilterState) -> DownloadsUiFilterState) {
        _filterState.value = transform(_filterState.value)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsDataStore.update(transform) }
    }

    fun addBookmark(title: String, url: String) {
        viewModelScope.launch {
            bookmarkRepository.addBookmark(title, url)
            _snackbarMessages.emit("Bookmark saved")
        }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch { bookmarkRepository.removeBookmark(id) }
    }

    fun openFile(task: DownloadTask) {
        val ctx = getApplication<Application>()
        val file = File(task.destination)
        if (!file.exists()) {
            viewModelScope.launch { _snackbarMessages.emit(ctx.getString(R.string.downloads_file_missing)) }
            return
        }
        runCatching {
            val intent = storageManager.buildOpenFileIntent(file, task.mimeType)
            ctx.startActivity(intent)
        }.onFailure {
            Toast.makeText(ctx, "No compatible viewer installed for ${task.mimeType}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(task: DownloadTask) {
        val ctx = getApplication<Application>()
        val file = File(task.destination)
        if (!file.exists()) {
            viewModelScope.launch { _snackbarMessages.emit(ctx.getString(R.string.downloads_file_missing)) }
            return
        }
        runCatching {
            val shareIntent = Intent.createChooser(
                storageManager.buildShareFileIntent(file, task.mimeType),
                ctx.getString(R.string.action_share)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(shareIntent)
        }
    }

    fun exportFileToUri(task: DownloadTask, targetUri: Uri) {
        viewModelScope.launch {
            val ok = storageManager.exportToSafUri(File(task.destination), targetUri)
            _snackbarMessages.emit(if (ok) "Exported ${task.filename}" else "Export failed")
        }
    }

    fun openExternalBrowser(url: String) {
        val ctx = getApplication<Application>()
        if (UrlValidator.validate(url, blockPrivateIps = false) is com.example.core.security.UrlValidationResult.Valid) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
            }
        }
    }
}
