package com.example.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<DownloadTaskEntity?>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE url = :url ORDER BY createdAt DESC LIMIT 1")
    suspend fun findByUrl(url: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE status IN ('QUEUED', 'WAITING_WIFI') ORDER BY queueOrder DESC, createdAt ASC")
    suspend fun getQueuedTasks(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE status IN ('CONNECTING', 'DOWNLOADING', 'VERIFYING')")
    suspend fun getActiveTasks(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE status = 'COMPLETED' ORDER BY completedAt DESC")
    fun observeCompleted(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT MAX(queueOrder) FROM download_tasks")
    suspend fun getMaxQueueOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadTaskEntity): Long

    @Update
    suspend fun update(entity: DownloadTaskEntity)

    @Query(
        "UPDATE download_tasks SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, " +
            "currentSpeed = :speed, status = :status WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        speed: Long,
        status: String
    )

    @Query("UPDATE download_tasks SET status = :status, currentSpeed = 0, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, errorMessage: String? = null)

    @Query("UPDATE download_tasks SET status = 'PAUSED', currentSpeed = 0 WHERE status IN ('CONNECTING', 'DOWNLOADING', 'QUEUED', 'VERIFYING', 'WAITING_WIFI')")
    suspend fun pauseAllActiveAndQueued()

    @Query("UPDATE download_tasks SET status = 'QUEUED', errorMessage = NULL WHERE status IN ('PAUSED', 'WAITING_WIFI')")
    suspend fun resumeAllPaused()

    @Query("UPDATE download_tasks SET status = 'QUEUED', errorMessage = NULL, retryCount = 0 WHERE status = 'FAILED'")
    suspend fun retryAllFailed()

    @Query("UPDATE download_tasks SET status = 'CANCELLED', currentSpeed = 0 WHERE status IN ('CONNECTING', 'DOWNLOADING', 'QUEUED', 'PAUSED', 'VERIFYING', 'WAITING_WIFI')")
    suspend fun cancelAllActiveAndQueued()

    @Query("UPDATE download_tasks SET folderName = :folderName WHERE id = :id")
    suspend fun updateFolder(id: Long, folderName: String)

    @Query("UPDATE download_tasks SET priority = :priority, queueOrder = :queueOrder WHERE id = :id")
    suspend fun updatePriorityAndOrder(id: Long, priority: String, queueOrder: Int)

    @Query("UPDATE download_tasks SET checksum = :checksum, signatureVerified = :signatureVerified WHERE id = :id")
    suspend fun updateVerification(id: Long, checksum: String?, signatureVerified: Boolean?)

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM download_tasks WHERE status = 'COMPLETED'")
    suspend fun deleteAllCompleted()
}
