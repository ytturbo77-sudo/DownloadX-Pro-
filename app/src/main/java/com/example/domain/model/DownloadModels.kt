package com.example.domain.model

enum class DownloadStatus {
    QUEUED,
    CONNECTING,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED,
    WAITING_WIFI;

    val isActive: Boolean
        get() = this == CONNECTING || this == DOWNLOADING || this == VERIFYING

    val isResumable: Boolean
        get() = this == PAUSED || this == FAILED || this == WAITING_WIFI || this == CANCELLED

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

enum class DownloadCategory {
    PDF_BOOKS,
    DOCUMENTS,
    VIDEOS,
    MUSIC,
    IMAGES,
    ARCHIVES,
    APPLICATIONS,
    OTHER
}

enum class DownloadPriority(val weight: Int) {
    LOW(0),
    NORMAL(1),
    HIGH(2)
}

enum class DownloadSortField {
    DATE,
    NAME,
    SIZE,
    STATUS,
    TYPE
}

enum class DownloadFilter {
    ALL,
    ACTIVE,
    QUEUED,
    PAUSED,
    COMPLETED,
    FAILED
}

data class DownloadTask(
    val id: Long = 0,
    val url: String,
    val filename: String,
    val mimeType: String = "application/octet-stream",
    val category: DownloadCategory = DownloadCategory.OTHER,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val currentSpeed: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val destination: String,
    val tempPath: String = "",
    val folderName: String = "",
    val priority: DownloadPriority = DownloadPriority.NORMAL,
    val queueOrder: Int = 0,
    val supportsRange: Boolean = false,
    val etag: String? = null,
    val lastModified: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val checksum: String? = null,
    val signatureVerified: Boolean? = null,
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val segmentsCount: Int = 1,
) {
    val progress: Float
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val etaSeconds: Long?
        get() = if (status == DownloadStatus.DOWNLOADING && currentSpeed > 0L && totalBytes > downloadedBytes) {
            (totalBytes - downloadedBytes) / currentSpeed
        } else {
            null
        }

    val sourceDomain: String
        get() = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
}

data class StorageStats(
    val totalDeviceBytes: Long = 0L,
    val availableDeviceBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val byCategory: Map<DownloadCategory, Long> = emptyMap(),
    val duplicateGroups: List<List<DownloadTask>> = emptyList(),
)

data class DownloadProbeResult(
    val finalUrl: String,
    val contentLength: Long,
    val contentType: String?,
    val contentDisposition: String?,
    val supportsRange: Boolean,
    val etag: String?,
    val lastModified: String?,
)
