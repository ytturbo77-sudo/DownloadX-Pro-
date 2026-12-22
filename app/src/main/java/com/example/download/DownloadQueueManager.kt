package com.example.download

import android.content.Context
import com.example.core.security.FileVerifier
import com.example.core.security.FilenameSanitizer
import com.example.core.security.UrlInvalidReason
import com.example.core.security.UrlValidationResult
import com.example.core.security.UrlValidator
import com.example.core.util.FileTypeDetector
import com.example.data.preferences.SettingsDataStore
import com.example.data.repository.DownloadRepository
import com.example.domain.model.AppSettings
import com.example.domain.model.DownloadPriority
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.network.HttpClientProvider
import com.example.network.NetworkMonitor
import com.example.notifications.DownloadNotificationHelper
import com.example.storage.StorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed class EnqueueResult {
    data class Queued(val taskId: Long, val duplicateWarning: Boolean = false) : EnqueueResult()
    data class Rejected(val reason: String, val isPrivateHost: Boolean = false) : EnqueueResult()
}

class DownloadQueueManager(
    private val context: Context,
    private val repository: DownloadRepository,
    private val settingsDataStore: SettingsDataStore,
    private val storageManager: StorageManager,
    private val networkMonitor: NetworkMonitor,
    private val notificationHelper: DownloadNotificationHelper,
) {
    companion object {
        const val MAX_PER_DOMAIN_CONCURRENT = 2
        const val THROUGHPUT_SAMPLE_CAPACITY = 40
        private const val DB_PROGRESS_MIN_INTERVAL_MS = 350L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val activeTaskDomains = ConcurrentHashMap<Long, String>()
    private val pauseFlags = ConcurrentHashMap<Long, Boolean>()
    private val lastDbEmitMillis = ConcurrentHashMap<Long, Long>()
    private val liveTaskSpeeds = ConcurrentHashMap<Long, Long>()
    private val liveTaskConnections = ConcurrentHashMap<Long, Int>()

    private val _throughputHistory = MutableStateFlow<List<Long>>(List(THROUGHPUT_SAMPLE_CAPACITY) { 0L })
    val throughputHistory: StateFlow<List<Long>> = _throughputHistory.asStateFlow()

    private val _activeConnections = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val activeConnections: StateFlow<Map<Long, Int>> = _activeConnections.asStateFlow()

    private val _activeDomains = MutableStateFlow<Map<String, Int>>(emptyMap())
    val activeDomains: StateFlow<Map<String, Int>> = _activeDomains.asStateFlow()

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    init {
        scope.launch {
            settingsDataStore.settingsFlow.collect { settings ->
                currentSettings = settings
            }
        }
        // Network switching recovery: pause on metered switch when wifiOnly, resume on Wi-Fi/reconnect
        scope.launch {
            networkMonitor.state.collect { netState ->
                if (!netState.isConnected || (currentSettings.wifiOnly && !netState.isWifiOrUnmetered)) {
                    pauseActiveForNetworkLoss(waitingForWifi = netState.isConnected && currentSettings.wifiOnly)
                } else if (currentSettings.autoResume) {
                    kickQueue()
                }
            }
        }
        // Rolling 1-second aggregate throughput sampler for dashboard chart
        scope.launch {
            while (true) {
                delay(1000L)
                val aggregateSpeed = if (activeJobs.isEmpty()) 0L else liveTaskSpeeds.values.sum()
                val next = (_throughputHistory.value.drop(1) + aggregateSpeed)
                _throughputHistory.value = next
            }
        }
        // Recover tasks stuck from previous process termination
        scope.launch {
            recoverStaleTasks()
        }
    }

    suspend fun recoverStaleTasks(): Int {
        val settings = settingsDataStore.settingsFlow.first()
        currentSettings = settings
        val staleActive = repository.getActiveTasks()
        staleActive.forEach { task ->
            val targetStatus = if (settings.autoResume && networkMonitor.canDownload(settings.wifiOnly)) {
                DownloadStatus.QUEUED
            } else if (settings.wifiOnly && !networkMonitor.readCurrentState().isWifiOrUnmetered) {
                DownloadStatus.WAITING_WIFI
            } else {
                DownloadStatus.PAUSED
            }
            repository.updateStatus(task.id, targetStatus)
        }
        if (staleActive.isNotEmpty() && settings.autoResume) {
            kickQueue()
        }
        return staleActive.size
    }

    internal fun pauseActiveForNetworkLoss(waitingForWifi: Boolean) {
        if (activeJobs.isEmpty()) return
        val newStatus = if (waitingForWifi) DownloadStatus.WAITING_WIFI else DownloadStatus.PAUSED
        val ids = activeJobs.keys.toList()
        ids.forEach { taskId ->
            pauseFlags[taskId] = true
            scope.launch {
                repository.updateStatus(taskId, newStatus)
                activeJobs[taskId]?.cancel()
                activeJobs.remove(taskId)
                clearTaskTelemetry(taskId)
            }
        }
    }

    fun hasActiveJobs(): Boolean = activeJobs.values.any { it.isActive }

    suspend fun enqueueUrl(
        rawUrl: String,
        priority: DownloadPriority = DownloadPriority.NORMAL,
        blockPrivateIps: Boolean = true,
    ): EnqueueResult {
        val validation = UrlValidator.validate(rawUrl, blockPrivateIps = blockPrivateIps)
        if (validation is UrlValidationResult.Invalid) {
            return EnqueueResult.Rejected(
                reason = validation.detail,
                isPrivateHost = validation.reason == UrlInvalidReason.PRIVATE_OR_LOCAL_HOST
            )
        }
        val valid = validation as UrlValidationResult.Valid

        val existing = repository.findByUrl(valid.normalizedUrl)
        val duplicateWarning = existing != null && existing.status == DownloadStatus.COMPLETED &&
            File(existing.destination).exists()

        val initialName = FilenameSanitizer.resolveFilename(valid.normalizedUrl)
        val mimeType = FileTypeDetector.resolveMimeType(initialName, null)
        val category = FileTypeDetector.detectCategory(initialName, mimeType)
        val queueOrder = repository.getNextQueueOrder() + (priority.weight * 100)

        val initialStatus = if (networkMonitor.canDownload(currentSettings.wifiOnly)) {
            DownloadStatus.QUEUED
        } else {
            DownloadStatus.WAITING_WIFI
        }

        val task = DownloadTask(
            url = valid.normalizedUrl,
            filename = initialName,
            mimeType = mimeType,
            category = category,
            status = initialStatus,
            destination = storageManager.getCategoryDirectory(category, currentSettings.autoCategorize).absolutePath + "/" + initialName,
            priority = priority,
            queueOrder = queueOrder,
        )

        val taskId = repository.insert(task)
        val tempFile = storageManager.createTempFile(taskId, initialName)
        repository.update(task.copy(id = taskId, tempPath = tempFile.absolutePath))

        kickQueue()
        DownloadQueueWorker.enqueue(context, currentSettings.wifiOnly)
        return EnqueueResult.Queued(taskId, duplicateWarning)
    }

    fun kickQueue() {
        scope.launch {
            val settings = settingsDataStore.settingsFlow.first()
            currentSettings = settings

            if (!networkMonitor.canDownload(settings.wifiOnly)) {
                val queued = repository.getQueuedTasks()
                queued.filter { it.status == DownloadStatus.QUEUED }.forEach {
                    repository.updateStatus(it.id, DownloadStatus.WAITING_WIFI)
                }
                return@launch
            }

            val slotsAvailable = (settings.maxConcurrentDownloads - activeJobs.size).coerceAtLeast(0)
            if (slotsAvailable == 0) return@launch

            val candidates = repository.getQueuedTasks()
            var started = 0
            for (task in candidates) {
                if (started >= slotsAvailable) break
                if (activeJobs.containsKey(task.id)) continue
                val domain = task.sourceDomain.lowercase()
                val domainActiveCount = activeTaskDomains.values.count { it == domain }
                if (domain.isNotBlank() && domainActiveCount >= MAX_PER_DOMAIN_CONCURRENT) {
                    continue
                }
                startTask(task, settings)
                started++
            }
        }
    }

    private fun startTask(task: DownloadTask, settings: AppSettings) {
        pauseFlags[task.id] = false
        val domain = task.sourceDomain.lowercase()
        activeTaskDomains[task.id] = domain
        liveTaskConnections[task.id] = 1
        publishTelemetryMaps()

        val job = scope.launch {
            try {
                repository.updateStatus(task.id, DownloadStatus.CONNECTING)
                val tempFile = if (task.tempPath.isNotBlank()) {
                    File(task.tempPath)
                } else {
                    storageManager.createTempFile(task.id, task.filename)
                }
                val client = HttpClientProvider.createClient(
                    connectTimeoutSeconds = settings.connectTimeoutSeconds,
                    readTimeoutSeconds = settings.readTimeoutSeconds,
                    blockPrivateIps = true
                )
                val executor = HttpDownloadExecutor(client)

                val result = executor.execute(
                    DownloadExecutionRequest(
                        taskId = task.id,
                        url = task.url,
                        tempFile = tempFile,
                        targetFileProvider = { resolvedName, category, _ ->
                            storageManager.allocateFinalFile(category, resolvedName, settings.autoCategorize)
                        },
                        existingBytes = task.downloadedBytes,
                        knownEtag = task.etag,
                        connectionsPerFile = settings.connectionsPerFile,
                        bufferSizeBytes = settings.bufferSizeKb * 1024,
                        maxRetries = settings.maxRetryCount,
                        retryDelaySeconds = settings.retryDelaySeconds,
                        bandwidthLimitBytesPerSec = settings.bandwidthLimitKbps * 1024L,
                        isPausedOrCancelled = { pauseFlags[task.id] == true },
                        onProbeComplete = { probe, resolvedName, mimeType, category ->
                            val segCount = if (probe.supportsRange && probe.contentLength >= HttpDownloadExecutor.MIN_SEGMENTED_SIZE_BYTES) {
                                settings.connectionsPerFile
                            } else {
                                1
                            }
                            liveTaskConnections[task.id] = segCount
                            publishTelemetryMaps()
                            val current = repository.getTask(task.id)
                            if (current != null) {
                                repository.update(
                                    current.copy(
                                        filename = resolvedName,
                                        mimeType = mimeType,
                                        category = category,
                                        totalBytes = probe.contentLength,
                                        supportsRange = probe.supportsRange,
                                        etag = probe.etag,
                                        lastModified = probe.lastModified,
                                        tempPath = tempFile.absolutePath,
                                        status = DownloadStatus.DOWNLOADING,
                                        segmentsCount = segCount
                                    )
                                )
                            }
                        },
                        onProgress = { downloaded, total, speed ->
                            liveTaskSpeeds[task.id] = speed
                            val now = System.currentTimeMillis()
                            val lastEmit = lastDbEmitMillis[task.id] ?: 0L
                            val isFinal = total > 0L && downloaded >= total
                            if (isFinal || now - lastEmit >= DB_PROGRESS_MIN_INTERVAL_MS) {
                                lastDbEmitMillis[task.id] = now
                                repository.updateProgress(task.id, downloaded, total, speed, DownloadStatus.DOWNLOADING)
                                if (settings.notificationsEnabled) {
                                    val currentName = repository.getTask(task.id)?.filename ?: task.filename
                                    notificationHelper.showProgress(task.id, currentName, downloaded, total, speed)
                                }
                            }
                        },
                        onVerifying = {
                            liveTaskSpeeds[task.id] = 0L
                            repository.updateStatus(task.id, DownloadStatus.VERIFYING)
                        }
                    )
                )

                when (result) {
                    is DownloadExecutionResult.Success -> {
                        val current = repository.getTask(task.id) ?: task
                        repository.update(
                            current.copy(
                                filename = result.filename,
                                mimeType = result.mimeType,
                                category = result.category,
                                totalBytes = result.totalBytes,
                                downloadedBytes = result.totalBytes,
                                currentSpeed = 0L,
                                status = DownloadStatus.COMPLETED,
                                destination = result.finalFile.absolutePath,
                                tempPath = "",
                                supportsRange = result.supportsRange,
                                segmentsCount = result.segmentsUsed,
                                etag = result.etag,
                                lastModified = result.lastModified,
                                completedAt = System.currentTimeMillis(),
                                checksum = result.sha256,
                                signatureVerified = result.signatureVerified,
                                errorMessage = null,
                            )
                        )
                        if (!settings.customTreeUri.isNullOrBlank()) {
                            storageManager.copyToSafTree(result.finalFile, settings.customTreeUri, result.mimeType)
                        }
                        if (settings.notificationsEnabled) {
                            notificationHelper.showCompleted(task.id, result.filename, result.totalBytes)
                        }
                    }

                    is DownloadExecutionResult.Paused -> {
                        val current = repository.getTask(task.id) ?: task
                        val finalStatus = when (current.status) {
                            DownloadStatus.CANCELLED -> DownloadStatus.CANCELLED
                            DownloadStatus.WAITING_WIFI -> DownloadStatus.WAITING_WIFI
                            else -> DownloadStatus.PAUSED
                        }
                        repository.update(
                            current.copy(
                                downloadedBytes = result.downloadedBytes,
                                totalBytes = if (result.totalBytes > 0) result.totalBytes else current.totalBytes,
                                supportsRange = result.supportsRange,
                                etag = result.etag ?: current.etag,
                                currentSpeed = 0L,
                                status = finalStatus,
                            )
                        )
                        if (finalStatus == DownloadStatus.PAUSED && settings.notificationsEnabled) {
                            notificationHelper.showProgress(
                                task.id,
                                current.filename,
                                result.downloadedBytes,
                                result.totalBytes,
                                0L,
                                paused = true
                            )
                        } else {
                            notificationHelper.cancelTaskNotification(task.id)
                        }
                    }

                    is DownloadExecutionResult.Failure -> {
                        val current = repository.getTask(task.id) ?: task
                        repository.update(
                            current.copy(
                                downloadedBytes = result.downloadedBytes,
                                currentSpeed = 0L,
                                status = DownloadStatus.FAILED,
                                errorMessage = result.errorMessage,
                                retryCount = result.retryCount,
                            )
                        )
                        if (settings.notificationsEnabled) {
                            notificationHelper.showFailed(task.id, current.filename, result.errorMessage)
                        }
                    }
                }
            } finally {
                activeJobs.remove(task.id)
                pauseFlags.remove(task.id)
                clearTaskTelemetry(task.id)
                kickQueue()
            }
        }
        activeJobs[task.id] = job
    }

    private fun clearTaskTelemetry(taskId: Long) {
        activeTaskDomains.remove(taskId)
        liveTaskSpeeds.remove(taskId)
        liveTaskConnections.remove(taskId)
        lastDbEmitMillis.remove(taskId)
        publishTelemetryMaps()
    }

    private fun publishTelemetryMaps() {
        _activeConnections.value = liveTaskConnections.toMap()
        val domainCounts = mutableMapOf<String, Int>()
        activeTaskDomains.values.forEach { d ->
            if (d.isNotBlank()) domainCounts[d] = (domainCounts[d] ?: 0) + 1
        }
        _activeDomains.value = domainCounts
    }

    fun pause(taskId: Long) {
        pauseFlags[taskId] = true
        scope.launch {
            repository.updateStatus(taskId, DownloadStatus.PAUSED)
            activeJobs[taskId]?.cancel()
            activeJobs.remove(taskId)
            clearTaskTelemetry(taskId)
        }
    }

    fun resume(taskId: Long) {
        scope.launch {
            repository.updateStatus(taskId, DownloadStatus.QUEUED, null)
            kickQueue()
            DownloadQueueWorker.enqueue(context, currentSettings.wifiOnly)
        }
    }

    fun cancel(taskId: Long) {
        pauseFlags[taskId] = true
        scope.launch {
            val task = repository.getTask(taskId)
            repository.updateStatus(taskId, DownloadStatus.CANCELLED)
            activeJobs[taskId]?.cancel()
            activeJobs.remove(taskId)
            clearTaskTelemetry(taskId)
            if (task != null && task.tempPath.isNotBlank()) {
                val tempFile = File(task.tempPath)
                HttpDownloadExecutor.cleanupSegmentsFor(tempFile)
                storageManager.deleteFileQuietly(task.tempPath)
            }
            notificationHelper.cancelTaskNotification(taskId)
        }
    }

    fun restart(taskId: Long) {
        scope.launch {
            val task = repository.getTask(taskId) ?: return@launch
            pauseFlags[taskId] = true
            activeJobs[taskId]?.cancel()
            activeJobs.remove(taskId)
            clearTaskTelemetry(taskId)
            if (task.tempPath.isNotBlank()) {
                HttpDownloadExecutor.cleanupSegmentsFor(File(task.tempPath))
                storageManager.deleteFileQuietly(task.tempPath)
            }
            val newTemp = storageManager.createTempFile(taskId, task.filename)
            repository.update(
                task.copy(
                    downloadedBytes = 0L,
                    currentSpeed = 0L,
                    status = DownloadStatus.QUEUED,
                    tempPath = newTemp.absolutePath,
                    errorMessage = null,
                    retryCount = 0,
                    checksum = null,
                    signatureVerified = null,
                    completedAt = null
                )
            )
            kickQueue()
        }
    }

    fun pauseAll() {
        activeJobs.keys.forEach { pauseFlags[it] = true }
        scope.launch {
            repository.pauseAll()
            activeJobs.values.forEach { it.cancel() }
            activeJobs.clear()
            activeTaskDomains.clear()
            liveTaskSpeeds.clear()
            liveTaskConnections.clear()
            publishTelemetryMaps()
        }
    }

    fun resumeAll() {
        scope.launch {
            repository.resumeAll()
            kickQueue()
            DownloadQueueWorker.enqueue(context, currentSettings.wifiOnly)
        }
    }

    fun retryFailed() {
        scope.launch {
            repository.retryAllFailed()
            kickQueue()
            DownloadQueueWorker.enqueue(context, currentSettings.wifiOnly)
        }
    }

    fun cancelAll() {
        activeJobs.keys.forEach { pauseFlags[it] = true }
        scope.launch {
            repository.cancelAll()
            activeJobs.values.forEach { it.cancel() }
            activeJobs.clear()
            activeTaskDomains.clear()
            liveTaskSpeeds.clear()
            liveTaskConnections.clear()
            publishTelemetryMaps()
        }
    }

    fun deleteTask(task: DownloadTask, deleteLocalFile: Boolean) {
        pauseFlags[task.id] = true
        scope.launch {
            activeJobs[task.id]?.cancel()
            activeJobs.remove(task.id)
            clearTaskTelemetry(task.id)
            if (task.tempPath.isNotBlank()) {
                HttpDownloadExecutor.cleanupSegmentsFor(File(task.tempPath))
                storageManager.deleteFileQuietly(task.tempPath)
            }
            if (deleteLocalFile && task.destination.isNotBlank()) {
                storageManager.deleteFileQuietly(task.destination)
            }
            notificationHelper.cancelTaskNotification(task.id)
            repository.deleteById(task.id)
        }
    }

    fun deleteTasks(tasks: List<DownloadTask>, deleteLocalFiles: Boolean) {
        tasks.forEach { deleteTask(it, deleteLocalFiles) }
    }

    fun moveTasksToFolder(taskIds: Collection<Long>, folderName: String) {
        scope.launch {
            val clean = folderName.trim()
            taskIds.forEach { id -> repository.updateFolder(id, clean) }
        }
    }

    suspend fun verifyTaskFile(taskId: Long): Boolean {
        val task = repository.getTask(taskId) ?: return false
        val file = File(task.destination)
        if (!file.exists()) {
            repository.updateVerification(taskId, null, false)
            return false
        }
        val result = FileVerifier.verify(file, task.totalBytes)
        repository.updateVerification(taskId, result.sha256, result.signatureMatchesExtension)
        return result.signatureMatchesExtension
    }
}
