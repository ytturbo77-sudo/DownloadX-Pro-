package com.example.data.repository

import com.example.database.DownloadDao
import com.example.database.DownloadTaskEntity
import com.example.domain.model.DownloadPriority
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadRepository(private val dao: DownloadDao) {

    val allTasks: Flow<List<DownloadTask>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    val completedTasks: Flow<List<DownloadTask>> = dao.observeCompleted().map { list -> list.map { it.toDomain() } }

    fun observeTask(id: Long): Flow<DownloadTask?> = dao.observeById(id).map { it?.toDomain() }

    suspend fun getTask(id: Long): DownloadTask? = dao.getById(id)?.toDomain()

    suspend fun findByUrl(url: String): DownloadTask? = dao.findByUrl(url)?.toDomain()

    suspend fun getQueuedTasks(): List<DownloadTask> = dao.getQueuedTasks().map { it.toDomain() }

    suspend fun getActiveTasks(): List<DownloadTask> = dao.getActiveTasks().map { it.toDomain() }

    suspend fun getNextQueueOrder(): Int = (dao.getMaxQueueOrder() ?: 0) + 1

    suspend fun insert(task: DownloadTask): Long = dao.insert(DownloadTaskEntity.fromDomain(task))

    suspend fun update(task: DownloadTask) = dao.update(DownloadTaskEntity.fromDomain(task))

    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        speed: Long,
        status: DownloadStatus,
    ) {
        dao.updateProgress(id, downloadedBytes, totalBytes, speed, status.name)
    }

    suspend fun updateStatus(id: Long, status: DownloadStatus, errorMessage: String? = null) {
        dao.updateStatus(id, status.name, errorMessage)
    }

    suspend fun pauseAll() = dao.pauseAllActiveAndQueued()

    suspend fun resumeAll() = dao.resumeAllPaused()

    suspend fun retryAllFailed() = dao.retryAllFailed()

    suspend fun cancelAll() = dao.cancelAllActiveAndQueued()

    suspend fun updateFolder(id: Long, folderName: String) = dao.updateFolder(id, folderName)

    suspend fun updatePriorityAndOrder(id: Long, priority: DownloadPriority, queueOrder: Int) =
        dao.updatePriorityAndOrder(id, priority.name, queueOrder)

    suspend fun updateVerification(id: Long, checksum: String?, signatureVerified: Boolean?) =
        dao.updateVerification(id, checksum, signatureVerified)

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun deleteAllCompleted() = dao.deleteAllCompleted()
}
