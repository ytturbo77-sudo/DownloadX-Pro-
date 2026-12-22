package com.example.drive

import com.example.domain.model.DownloadTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

sealed class DriveExportStatus {
    data object NotConfigured : DriveExportStatus()
    data class Ready(val accountEmail: String) : DriveExportStatus()
    data class Uploading(val taskId: Long, val uploadedBytes: Long, val totalBytes: Long) : DriveExportStatus() {
        val progress: Float
            get() = if (totalBytes > 0L) (uploadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Uploaded(val taskId: Long, val remoteFileId: String) : DriveExportStatus()
    data class Error(val message: String) : DriveExportStatus()
}

interface DriveExportModule {
    val statusFlow: StateFlow<DriveExportStatus>
    fun getStatus(): DriveExportStatus
    fun isConfigured(): Boolean
    suspend fun uploadFile(task: DownloadTask): DriveExportStatus
}

/**
 * Real Google Drive v3 Resumable Upload implementation using official OAuth 2.0 bearer tokens.
 * - No hardcoded credentials or API keys.
 * - Initiates resumable upload session via POST ?uploadType=resumable.
 * - Streams file chunks via PUT with Content-Range headers (never loads large files into RAM).
 * - Recovers from interruptions by querying server offset (HTTP 308 Resume Incomplete + Range: bytes=0-*).
 */
class GoogleDriveResumableExportModule(
    private val client: OkHttpClient,
    private val accessTokenProvider: suspend () -> String?,
    private val accountEmailProvider: () -> String? = { null },
    private val initiateUploadUrl: String = "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable",
    private val chunkSizeBytes: Int = 256 * 1024 * 2, // 512 KB (multiple of 256 KB per Drive spec)
    private val maxChunkRetries: Int = 3,
) : DriveExportModule {

    private val _statusFlow = MutableStateFlow<DriveExportStatus>(DriveExportStatus.NotConfigured)
    override val statusFlow: StateFlow<DriveExportStatus> = _statusFlow.asStateFlow()

    override fun isConfigured(): Boolean {
        return !accountEmailProvider().isNullOrBlank()
    }

    override fun getStatus(): DriveExportStatus {
        val email = accountEmailProvider()
        return if (!email.isNullOrBlank() && _statusFlow.value is DriveExportStatus.NotConfigured) {
            DriveExportStatus.Ready(email)
        } else {
            _statusFlow.value
        }
    }

    override suspend fun uploadFile(task: DownloadTask): DriveExportStatus = withContext(Dispatchers.IO) {
        val token = accessTokenProvider()
        if (token.isNullOrBlank()) {
            val status = DriveExportStatus.NotConfigured
            _statusFlow.value = status
            return@withContext status
        }

        val file = File(task.destination)
        if (!file.exists() || !file.canRead()) {
            val err = DriveExportStatus.Error("Local file missing or unreadable: ${task.filename}")
            _statusFlow.value = err
            return@withContext err
        }

        val totalBytes = file.length()
        val sessionUri = try {
            initiateSession(token, task.filename, task.mimeType.ifBlank { "application/octet-stream" }, totalBytes)
        } catch (e: Exception) {
            val err = DriveExportStatus.Error("Failed to start Drive upload: ${e.message}")
            _statusFlow.value = err
            return@withContext err
        }

        var offset = 0L
        var attempt = 0

        RandomAccessFile(file, "r").use { raf ->
            while (offset < totalBytes || (totalBytes == 0L && offset == 0L)) {
                val endExclusive = (offset + chunkSizeBytes).coerceAtMost(totalBytes)
                val chunkLength = (endExclusive - offset).toInt()
                val rangeHeader = if (totalBytes == 0L) {
                    "bytes */0"
                } else {
                    "bytes $offset-${endExclusive - 1}/$totalBytes"
                }

                try {
                    val body = object : RequestBody() {
                        override fun contentType() = task.mimeType.ifBlank { "application/octet-stream" }.toMediaType()
                        override fun contentLength() = chunkLength.toLong()
                        override fun writeTo(sink: BufferedSink) {
                            val buf = ByteArray(16 * 1024)
                            raf.seek(offset)
                            var remaining = chunkLength
                            while (remaining > 0) {
                                val read = raf.read(buf, 0, remaining.coerceAtMost(buf.size))
                                if (read == -1) break
                                sink.write(buf, 0, read)
                                remaining -= read
                            }
                        }
                    }

                    val req = Request.Builder()
                        .url(sessionUri)
                        .header("Authorization", "Bearer $token")
                        .header("Content-Range", rangeHeader)
                        .put(body)
                        .build()

                    client.newCall(req).execute().use { resp ->
                        when (resp.code) {
                            200, 201 -> {
                                val json = resp.body?.string().orEmpty()
                                val id = runCatching { JSONObject(json).optString("id") }.getOrDefault("")
                                val done = DriveExportStatus.Uploaded(task.id, id.ifBlank { "uploaded" })
                                _statusFlow.value = done
                                return@withContext done
                            }
                            308 -> {
                                val confirmed = parseConfirmedOffset(resp.header("Range"))
                                offset = if (confirmed != null) confirmed + 1 else endExclusive
                                attempt = 0
                                _statusFlow.value = DriveExportStatus.Uploading(task.id, offset, totalBytes)
                            }
                            429, 500, 502, 503, 504 -> {
                                attempt++
                                if (attempt > maxChunkRetries) {
                                    throw IOException("Drive upload failed with HTTP ${resp.code}")
                                }
                                delay(500L * attempt)
                                offset = queryServerOffset(token, sessionUri, totalBytes) ?: offset
                            }
                            else -> {
                                throw IOException("Drive upload rejected with HTTP ${resp.code}")
                            }
                        }
                    }
                } catch (e: Exception) {
                    attempt++
                    if (attempt > maxChunkRetries) {
                        val err = DriveExportStatus.Error(e.message ?: "Drive upload failed")
                        _statusFlow.value = err
                        return@withContext err
                    }
                    delay(500L * attempt)
                    offset = runCatching { queryServerOffset(token, sessionUri, totalBytes) }.getOrNull() ?: offset
                }
            }
        }

        val err = DriveExportStatus.Error("Upload ended without confirmation from Google Drive")
        _statusFlow.value = err
        err
    }

    private fun initiateSession(token: String, filename: String, mimeType: String, totalBytes: Long): String {
        val metadataJson = JSONObject().put("name", filename).toString()
        val req = Request.Builder()
            .url(initiateUploadUrl)
            .header("Authorization", "Bearer $token")
            .header("X-Upload-Content-Type", mimeType)
            .header("X-Upload-Content-Length", totalBytes.toString())
            .post(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code}: unable to create resumable session")
            }
            return resp.header("Location")
                ?: throw IOException("Missing Location header in Drive resumable session response")
        }
    }

    private fun queryServerOffset(token: String, sessionUri: String, totalBytes: Long): Long? {
        val req = Request.Builder()
            .url(sessionUri)
            .header("Authorization", "Bearer $token")
            .header("Content-Range", "bytes */$totalBytes")
            .put(ByteArray(0).toRequestBody(null))
            .build()
        return client.newCall(req).execute().use { resp ->
            if (resp.code == 308) {
                parseConfirmedOffset(resp.header("Range"))?.plus(1)
            } else null
        }
    }

    private fun parseConfirmedOffset(rangeHeader: String?): Long? {
        if (rangeHeader.isNullOrBlank()) return null
        val match = Regex("""bytes=0-(\d+)""", RegexOption.IGNORE_CASE).find(rangeHeader.trim())
        return match?.groupValues?.getOrNull(1)?.toLongOrNull()
    }
}
