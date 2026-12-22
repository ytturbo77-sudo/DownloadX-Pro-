package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.DownloadXApp

class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? DownloadXApp ?: return
        val taskId = intent.getLongExtra(DownloadNotificationHelper.EXTRA_TASK_ID, -1L)
        if (taskId <= 0L) return

        when (intent.action) {
            DownloadNotificationHelper.ACTION_PAUSE -> app.container.downloadQueueManager.pause(taskId)
            DownloadNotificationHelper.ACTION_RESUME -> app.container.downloadQueueManager.resume(taskId)
            DownloadNotificationHelper.ACTION_CANCEL -> app.container.downloadQueueManager.cancel(taskId)
        }
    }
}
