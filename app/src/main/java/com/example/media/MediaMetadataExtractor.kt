package com.example.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class AudioFileMetadata(
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val bitrateBps: Long,
)

/**
 * Extracts real video frame thumbnails and audio metadata using MediaMetadataRetriever,
 * with an LRU memory cache to avoid repeated decoding during Compose scrolling.
 */
object MediaMetadataExtractor {
    private val videoThumbCache = object : LruCache<String, Bitmap>(24) {}
    private val audioMetaCache = object : LruCache<String, AudioFileMetadata>(128) {}

    suspend fun getVideoThumbnail(file: File): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead()) return@withContext null
        val key = "${file.absolutePath}:${file.lastModified()}"
        videoThumbCache.get(key)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        val bitmap = runCatching {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        }.getOrNull()
        runCatching { retriever.release() }

        if (bitmap != null) {
            val scaled = if (bitmap.width > 320) {
                val ratio = bitmap.height.toFloat() / bitmap.width.toFloat()
                Bitmap.createScaledBitmap(bitmap, 320, (320 * ratio).toInt().coerceAtLeast(1), true)
            } else bitmap
            videoThumbCache.put(key, scaled)
            scaled
        } else null
    }

    suspend fun getAudioMetadata(file: File): AudioFileMetadata? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead()) return@withContext null
        val key = "${file.absolutePath}:${file.lastModified()}"
        audioMetaCache.get(key)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        val meta = runCatching {
            retriever.setDataSource(file.absolutePath)
            AudioFileMetadata(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() },
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() },
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() },
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L,
            )
        }.getOrNull()
        runCatching { retriever.release() }

        if (meta != null) {
            audioMetaCache.put(key, meta)
        }
        meta
    }
}
