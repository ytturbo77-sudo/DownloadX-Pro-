package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.util.Formatters

class DownloadNotificationHelper(private val context: Context) {

    companion object {
        const val CHANNEL_DOWNLOADS = "downloadx_active_downloads"
        const val CHANNEL_COMPLETED = "downloadx_completed"
        const val ACTION_PAUSE = "com.example.downloadx.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.downloadx.ACTION_RESUME"
        const val ACTION_CANCEL = "com.example.downloadx.ACTION_CANCEL"
        const val EXTRA_TASK_ID = "extra_task_id"
        const val SUMMARY_NOTIFICATION_ID = 9001
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val activeChannel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                context.getString(R.string.notif_channel_downloads),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_channel_downloads_desc)
                setShowBadge(false)
            }
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETED,
                context.getString(R.string.notif_channel_completed),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_completed_desc)
            }
            notificationManager.createNotificationChannel(activeChannel)
            notificationManager.createNotificationChannel(completeChannel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildProgressNotification(
        taskId: Long,
        filename: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        paused: Boolean = false,
    ): Notification {
        val percent = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val indeterminate = totalBytes <= 0L && !paused

        val contentIntent = PendingIntent.getActivity(
            context,
            taskId.toInt(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseOrResumeIntent = actionPendingIntent(
            if (paused) ACTION_RESUME else ACTION_PAUSE,
            taskId
        )
        val cancelIntent = actionPendingIntent(ACTION_CANCEL, taskId)

        val statusText = if (paused) {
            context.getString(R.string.status_paused)
        } else {
            val speedStr = Formatters.formatSpeed(speedBytesPerSec)
            if (totalBytes > 0L) "$percent% · $speedStr" else "${Formatters.formatBytes(downloadedBytes)} · $speedStr"
        }

        return NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(filename)
            .setContentText(statusText)
            .setProgress(100, percent, indeterminate)
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .addAction(
                0,
                context.getString(if (paused) R.string.action_resume else R.string.action_pause),
                pauseOrResumeIntent
            )
            .addAction(0, context.getString(R.string.action_cancel), cancelIntent)
            .build()
    }

    fun showProgress(
        taskId: Long,
        filename: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        paused: Boolean = false,
    ) {
        if (!hasNotificationPermission()) return
        val notification = buildProgressNotification(taskId, filename, downloadedBytes, totalBytes, speedBytesPerSec, paused)
        notificationManager.notify(taskNotificationId(taskId), notification)
    }

    fun showCompleted(taskId: Long, filename: String, totalBytes: Long) {
        if (!hasNotificationPermission()) return
        cancelTaskNotification(taskId)
        val contentIntent = PendingIntent.getActivity(
            context,
            taskId.toInt() + 1000,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETED)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.notif_complete_title))
            .setContentText("$filename · ${Formatters.formatBytes(totalBytes)}")
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        notificationManager.notify(taskNotificationId(taskId) + 5000, notification)
    }

    fun showFailed(taskId: Long, filename: String, error: String) {
        if (!hasNotificationPermission()) return
        cancelTaskNotification(taskId)
        val retryIntent = actionPendingIntent(ACTION_RESUME, taskId)
        val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETED)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.notif_failed_title))
            .setContentText("$filename — $error")
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.action_retry), retryIntent)
            .build()
        notificationManager.notify(taskNotificationId(taskId) + 5000, notification)
    }

    fun cancelTaskNotification(taskId: Long) {
        notificationManager.cancel(taskNotificationId(taskId))
    }

    private fun actionPendingIntent(action: String, taskId: Long): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TASK_ID, taskId)
        }
        val reqCode = (taskId * 10L + action.hashCode().and(0x7)).toInt()
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun taskNotificationId(taskId: Long): Int = (1000 + (taskId % 1000)).toInt()
}
