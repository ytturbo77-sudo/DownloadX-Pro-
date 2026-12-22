package com.example.network

import kotlinx.coroutines.delay

/**
 * Cooperative token-bucket limiter for download bandwidth throttling.
 * A limit of 0 bytes/sec disables throttling completely.
 */
class BandwidthLimiter(@Volatile var maxBytesPerSecond: Long = 0L) {
    private var windowStartNanos: Long = System.nanoTime()
    private var bytesInWindow: Long = 0L

    @Synchronized
    fun recordAndComputeDelayMs(bytesRead: Int): Long {
        val limit = maxBytesPerSecond
        if (limit <= 0L || bytesRead <= 0) return 0L

        val now = System.nanoTime()
        val elapsedMs = (now - windowStartNanos) / 1_000_000L
        if (elapsedMs >= 1000L) {
            windowStartNanos = now
            bytesInWindow = 0L
        }
        bytesInWindow += bytesRead
        val expectedMs = (bytesInWindow * 1000L) / limit
        val actualElapsedMs = ((now - windowStartNanos) / 1_000_000L).coerceAtLeast(0L)
        return (expectedMs - actualElapsedMs).coerceAtLeast(0L)
    }

    suspend fun awaitIfNeeded(bytesRead: Int) {
        val waitMs = recordAndComputeDelayMs(bytesRead)
        if (waitMs > 0L) {
            delay(waitMs.coerceAtMost(500L))
        }
    }
}
