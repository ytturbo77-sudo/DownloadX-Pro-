package com.example.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object Formatters {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Unknown"
        if (bytes == 0L) return "0 B"
        val unit = 1024.0
        if (bytes < unit) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(unit)).toInt().coerceAtMost(4)
        val suffix = listOf("B", "KB", "MB", "GB", "TB")[exp]
        val value = bytes / unit.pow(exp.toDouble())
        return if (value >= 100) {
            String.format(Locale.US, "%.0f %s", value, suffix)
        } else {
            String.format(Locale.US, "%.1f %s", value, suffix)
        }
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSecond)}/s"
    }

    fun formatEta(seconds: Long?): String {
        if (seconds == null || seconds < 0L) return "--"
        return when {
            seconds < 60L -> "${seconds}s"
            seconds < 3600L -> "${seconds / 60}m ${seconds % 60}s"
            else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
        }
    }

    fun formatDurationMs(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatDate(timestampMillis: Long, locale: Locale = Locale.getDefault()): String {
        return SimpleDateFormat("MMM d, HH:mm", locale).format(Date(timestampMillis))
    }

    fun formatPercentage(progress: Float): String {
        return "${(progress.coerceIn(0f, 1f) * 100f).toInt()}%"
    }
}
