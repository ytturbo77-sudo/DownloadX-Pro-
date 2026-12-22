package com.example.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.DownloadXApp
import com.example.notifications.DownloadNotificationHelper
import kotlinx.coroutines.delay

class DownloadQueueWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DownloadXApp ?: return Result.failure()
        val manager = app.container.downloadQueueManager
        val notifHelper = app.container.notificationHelper

        // Promote to foreground service when permitted by Android 12+ background rules
        if (notifHelper.hasNotificationPermission()) {
            runCatching {
                setForeground(createForegroundInfo(notifHelper))
            }
        }

        manager.kickQueue()

        var safetyTicks = 0
        while (manager.hasActiveJobs() && safetyTicks < 60 * 30) {
            delay(1000L)
            safetyTicks++
        }
        return Result.success()
    }

    private fun createForegroundInfo(notifHelper: DownloadNotificationHelper): ForegroundInfo {
        val notification = notifHelper.buildProgressNotification(
            taskId = DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID.toLong(),
            filename = "DownloadX Pro",
            downloadedBytes = 0L,
            totalBytes = -1L,
            speedBytesPerSec = 0L,
            paused = false
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "downloadx_queue_worker"

        fun enqueue(context: Context, wifiOnly: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<DownloadQueueWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
