package com.example.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadPriority
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask

@Entity(
    tableName = "download_tasks",
    indices = [
        Index(value = ["url"]),
        Index(value = ["status"]),
        Index(value = ["category"]),
        Index(value = ["createdAt"])
    ]
)
data class DownloadTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val filename: String,
    val mimeType: String,
    val category: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val currentSpeed: Long,
    val status: String,
    val destination: String,
    val tempPath: String,
    val folderName: String,
    val priority: String,
    val queueOrder: Int,
    val supportsRange: Boolean,
    val etag: String?,
    val lastModified: String?,
    val createdAt: Long,
    val completedAt: Long?,
    val checksum: String?,
    val signatureVerified: Boolean?,
    val errorMessage: String?,
    val retryCount: Int,
    val segmentsCount: Int,
) {
    fun toDomain(): DownloadTask = DownloadTask(
        id = id,
        url = url,
        filename = filename,
        mimeType = mimeType,
        category = runCatching { DownloadCategory.valueOf(category) }.getOrDefault(DownloadCategory.OTHER),
        totalBytes = totalBytes,
        downloadedBytes = downloadedBytes,
        currentSpeed = currentSpeed,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED),
        destination = destination,
        tempPath = tempPath,
        folderName = folderName,
        priority = runCatching { DownloadPriority.valueOf(priority) }.getOrDefault(DownloadPriority.NORMAL),
        queueOrder = queueOrder,
        supportsRange = supportsRange,
        etag = etag,
        lastModified = lastModified,
        createdAt = createdAt,
        completedAt = completedAt,
        checksum = checksum,
        signatureVerified = signatureVerified,
        errorMessage = errorMessage,
        retryCount = retryCount,
        segmentsCount = segmentsCount
    )

    companion object {
        fun fromDomain(task: DownloadTask): DownloadTaskEntity = DownloadTaskEntity(
            id = task.id,
            url = task.url,
            filename = task.filename,
            mimeType = task.mimeType,
            category = task.category.name,
            totalBytes = task.totalBytes,
            downloadedBytes = task.downloadedBytes,
            currentSpeed = task.currentSpeed,
            status = task.status.name,
            destination = task.destination,
            tempPath = task.tempPath,
            folderName = task.folderName,
            priority = task.priority.name,
            queueOrder = task.queueOrder,
            supportsRange = task.supportsRange,
            etag = task.etag,
            lastModified = task.lastModified,
            createdAt = task.createdAt,
            completedAt = task.completedAt,
            checksum = task.checksum,
            signatureVerified = task.signatureVerified,
            errorMessage = task.errorMessage,
            retryCount = task.retryCount,
            segmentsCount = task.segmentsCount
        )
    }
}
