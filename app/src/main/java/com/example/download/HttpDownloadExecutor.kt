package com.example.download

import com.example.core.security.FileVerifier
import com.example.core.security.FilenameSanitizer
import com.example.core.util.FileTypeDetector
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadProbeResult
import com.example.network.BandwidthLimiter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

data class DownloadExecutionRequest(
    val taskId: Long,
    val url: String,
    val tempFile: File,
    val targetFileProvider: (resolvedName: String, category: DownloadCategory, mimeType: String) -> File,
    val existingBytes: Long = 0L,
    val knownEtag: String? = null,
    val connectionsPerFile: Int = 4,
    val bufferSizeBytes: Int = 64 * 1024,
    val maxRetries: Int = 3,
    val retryDelaySeconds: Int = 5,
    val bandwidthLimitBytesPerSec: Long = 0L,
    val isPausedOrCancelled: () -> Boolean = { false },
    val onProbeComplete: suspend (probe: DownloadProbeResult, resolvedName: String, mimeType: String, category: DownloadCategory) -> Unit = { _, _, _, _ -> },
    val onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit = { _, _, _ -> },
    val onVerifying: suspend () -> Unit = {},
)

sealed class DownloadExecutionResult {
    data class Success(
        val finalFile: File,
        val filename: String,
        val mimeType: String,
        val category: DownloadCategory,
        val totalBytes: Long,
        val sha256: String?,
        val signatureVerified: Boolean,
        val supportsRange: Boolean,
        val segmentsUsed: Int,
        val etag: String?,
        val lastModified: String?,
    ) : DownloadExecutionResult()

    data class Paused(val downloadedBytes: Long, val totalBytes: Long, val supportsRange: Boolean, val etag: String?) : DownloadExecutionResult()
    data class Failure(val errorMessage: String, val retryCount: Int, val downloadedBytes: Long) : DownloadExecutionResult()
}

/**
 * Pure Kotlin + OkHttp download executor supporting:
 * - Validated HTTP Range probing (HEAD with GET Range: bytes=0-0 fallback)
 * - Per-file Mutex lock to prevent overlapping writes
 * - Isolated .seg_N segment files with canonical path confinement
 * - Strict Content-Range start/end verification before append (If-Range + ETag)
 * - Graceful handling of invalid Content-Length headers and non-Range servers
 * - Retry-After handling, bandwidth throttling, SHA-256 & magic-byte verification
 */
class HttpDownloadExecutor(private val client: OkHttpClient) {

    companion object {
        const val MIN_SEGMENTED_SIZE_BYTES = 512L * 1024L // 512 KB
        private const val PROGRESS_EMIT_INTERVAL_MS = 300L
        private val fileWriteLocks = ConcurrentHashMap<String, Mutex>()

        fun cleanupSegmentsFor(tempFile: File) {
            val parent = tempFile.parentFile ?: return
            val prefix = "${tempFile.name}.seg_"
            parent.listFiles()?.forEach { child ->
                if (child.name.startsWith(prefix)) {
                    runCatching { child.delete() }
                }
            }
        }
    }

    suspend fun probe(url: String): DownloadProbeResult = withContext(Dispatchers.IO) {
        val headResult = runCatching {
            val req = Request.Builder().url(url).head().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val length = parseValidContentLength(resp.header("Content-Length"))
                    val acceptRanges = resp.header("Accept-Ranges")?.lowercase()?.contains("bytes") == true
                    DownloadProbeResult(
                        finalUrl = resp.request.url.toString(),
                        contentLength = length,
                        contentType = resp.header("Content-Type"),
                        contentDisposition = resp.header("Content-Disposition"),
                        supportsRange = acceptRanges,
                        etag = resp.header("ETag"),
                        lastModified = resp.header("Last-Modified"),
                    )
                } else {
                    null
                }
            }
        }.getOrNull()

        if (headResult != null && (headResult.contentLength > 0L || headResult.supportsRange)) {
            return@withContext headResult
        }

        // Fallback: GET with Range: bytes=0-0
        val rangeReq = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-0")
            .get()
            .build()
        client.newCall(rangeReq).execute().use { resp ->
            val supportsRange = resp.code == 206 || resp.header("Accept-Ranges")?.lowercase()?.contains("bytes") == true
            val totalFromRange = parseContentRangeTotal(resp.header("Content-Range"))
            val length = totalFromRange
                ?: if (resp.code == 200) parseValidContentLength(resp.header("Content-Length")) else -1L
            DownloadProbeResult(
                finalUrl = resp.request.url.toString(),
                contentLength = length,
                contentType = resp.header("Content-Type"),
                contentDisposition = resp.header("Content-Disposition"),
                supportsRange = supportsRange,
                etag = resp.header("ETag"),
                lastModified = resp.header("Last-Modified"),
            )
        }
    }

    suspend fun execute(request: DownloadExecutionRequest): DownloadExecutionResult = withContext(Dispatchers.IO) {
        val lockKey = request.tempFile.canonicalPath
        val lock = fileWriteLocks.computeIfAbsent(lockKey) { Mutex() }

        lock.withLock {
            executeLocked(request)
        }
    }

    private suspend fun executeLocked(request: DownloadExecutionRequest): DownloadExecutionResult {
        val limiter = BandwidthLimiter(request.bandwidthLimitBytesPerSec)
        var attempt = 0
        var lastError = "Unknown download error"
        var lastDownloaded = request.existingBytes.coerceAtLeast(
            if (request.tempFile.exists()) request.tempFile.length() else 0L
        )
        var knownTotal = -1L
        var supportsRange = false
        var etag = request.knownEtag

        while (attempt <= request.maxRetries) {
            if (request.isPausedOrCancelled()) {
                return DownloadExecutionResult.Paused(lastDownloaded, knownTotal, supportsRange, etag)
            }

            try {
                val probe = probe(request.url)
                supportsRange = probe.supportsRange
                knownTotal = probe.contentLength
                etag = probe.etag ?: request.knownEtag

                val resolvedName = FilenameSanitizer.resolveFilename(
                    url = probe.finalUrl,
                    contentDisposition = probe.contentDisposition,
                    mimeType = probe.contentType,
                )
                val mimeType = FileTypeDetector.resolveMimeType(resolvedName, probe.contentType)
                val category = FileTypeDetector.detectCategory(resolvedName, mimeType)

                request.onProbeComplete(probe, resolvedName, mimeType, category)

                val useSegmented = supportsRange &&
                    knownTotal >= MIN_SEGMENTED_SIZE_BYTES &&
                    request.connectionsPerFile > 1 &&
                    !request.tempFile.exists()

                val segmentsUsed: Int
                val bytesDownloaded = if (useSegmented) {
                    val count = request.connectionsPerFile.coerceIn(2, 8)
                    segmentsUsed = count
                    downloadSegmented(
                        url = probe.finalUrl,
                        tempFile = request.tempFile,
                        totalBytes = knownTotal,
                        segments = count,
                        etag = etag,
                        bufferSize = request.bufferSizeBytes,
                        limiter = limiter,
                        isPausedOrCancelled = request.isPausedOrCancelled,
                        onProgress = request.onProgress,
                    )
                } else {
                    segmentsUsed = 1
                    downloadSingleStream(
                        url = probe.finalUrl,
                        tempFile = request.tempFile,
                        expectedTotal = knownTotal,
                        supportsRange = supportsRange,
                        etag = etag,
                        bufferSize = request.bufferSizeBytes,
                        limiter = limiter,
                        isPausedOrCancelled = request.isPausedOrCancelled,
                        onProgress = request.onProgress,
                    )
                }

                lastDownloaded = bytesDownloaded

                if (request.isPausedOrCancelled()) {
                    return DownloadExecutionResult.Paused(lastDownloaded, knownTotal, supportsRange, etag)
                }

                if (knownTotal > 0L && bytesDownloaded < knownTotal) {
                    throw IOException("Incomplete download: got $bytesDownloaded of $knownTotal bytes")
                }

                request.onVerifying()

                val effectiveExpected = if (knownTotal > 0L) knownTotal else -1L
                val verification = FileVerifier.verify(request.tempFile, effectiveExpected)
                val detectedCategory = FileTypeDetector.detectCategory(
                    filename = resolvedName,
                    mimeType = mimeType,
                    signature = verification.detectedSignature
                )
                val finalFile = request.targetFileProvider(resolvedName, detectedCategory, mimeType)
                finalFile.parentFile?.mkdirs()

                moveSafely(request.tempFile, finalFile)
                cleanupSegmentsFor(request.tempFile)

                return DownloadExecutionResult.Success(
                    finalFile = finalFile,
                    filename = finalFile.name,
                    mimeType = mimeType,
                    category = detectedCategory,
                    totalBytes = finalFile.length(),
                    sha256 = verification.sha256,
                    signatureVerified = verification.signatureMatchesExtension,
                    supportsRange = supportsRange,
                    segmentsUsed = segmentsUsed,
                    etag = etag,
                    lastModified = probe.lastModified,
                )
            } catch (e: PausedSignalException) {
                return DownloadExecutionResult.Paused(e.downloadedBytes, knownTotal, supportsRange, etag)
            } catch (e: RetryAfterHttpException) {
                lastError = e.message ?: "HTTP ${e.code}"
                if (attempt >= request.maxRetries) break
                val waitSec = e.retryAfterSeconds.coerceIn(1, 30)
                delay(waitSec * 1000L)
                attempt++
            } catch (e: NonRetryableHttpException) {
                lastError = e.message ?: "HTTP ${e.code}"
                break
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                if (request.isPausedOrCancelled()) {
                    return DownloadExecutionResult.Paused(lastDownloaded, knownTotal, supportsRange, etag)
                }
                lastError = e.message ?: e.javaClass.simpleName
                if (attempt >= request.maxRetries) break
                val delayMs = (request.retryDelaySeconds.coerceAtLeast(1) * 1000L) * (attempt + 1).coerceAtMost(4)
                delay(delayMs)
                attempt++
            }
        }

        return DownloadExecutionResult.Failure(
            errorMessage = lastError,
            retryCount = attempt,
            downloadedBytes = lastDownloaded
        )
    }

    private suspend fun downloadSingleStream(
        url: String,
        tempFile: File,
        expectedTotal: Long,
        supportsRange: Boolean,
        etag: String?,
        bufferSize: Int,
        limiter: BandwidthLimiter,
        isPausedOrCancelled: () -> Boolean,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Long {
        tempFile.parentFile?.mkdirs()
        var existingBytes = if (tempFile.exists() && supportsRange) tempFile.length() else 0L

        if (expectedTotal > 0L && existingBytes > expectedTotal) {
            // Corrupted/stale partial file larger than target — reset cleanly
            tempFile.delete()
            existingBytes = 0L
        } else if (expectedTotal > 0L && existingBytes == expectedTotal) {
            onProgress(existingBytes, expectedTotal, 0L)
            return existingBytes
        }

        val reqBuilder = Request.Builder().url(url).get()
        if (existingBytes > 0L && supportsRange) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
            if (!etag.isNullOrBlank()) {
                reqBuilder.header("If-Range", etag)
            }
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            validateResponseCode(resp)

            val isPartial = resp.code == 206
            val contentRangeHeader = resp.header("Content-Range")
            val rangeStart = if (isPartial) parseContentRangeStart(contentRangeHeader) else null

            // Guard against corrupting partial files if a server returns a mismatched 206 offset
            if (existingBytes > 0L && isPartial && rangeStart != existingBytes) {
                tempFile.delete()
                throw IOException("Mismatched Content-Range start ($rangeStart != $existingBytes); restarting from 0")
            }

            // Append ONLY when HTTP 206 matches our exact requested start offset
            val append = existingBytes > 0L && isPartial && rangeStart == existingBytes
            var downloaded = if (append) existingBytes else 0L

            val headerLength = parseValidContentLength(resp.header("Content-Length"))
            val totalBytes = when {
                isPartial -> parseContentRangeTotal(contentRangeHeader) ?: expectedTotal
                headerLength > 0L -> headerLength
                else -> expectedTotal
            }

            val body = resp.body ?: throw IOException("Empty response body")
            val buffer = ByteArray(bufferSize.coerceIn(4096, 512 * 1024))
            var lastEmitTime = System.currentTimeMillis()
            var windowBytes = 0L

            FileOutputStream(tempFile, append).use { output ->
                body.byteStream().use { input ->
                    while (true) {
                        coroutineContext.ensureActive()
                        if (isPausedOrCancelled()) {
                            output.flush()
                            throw PausedSignalException(downloaded)
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        windowBytes += read

                        limiter.awaitIfNeeded(read)

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastEmitTime
                        if (elapsed >= PROGRESS_EMIT_INTERVAL_MS) {
                            val speed = (windowBytes * 1000L) / elapsed.coerceAtLeast(1L)
                            onProgress(downloaded, totalBytes, speed)
                            lastEmitTime = now
                            windowBytes = 0L
                        }
                    }
                    output.flush()
                }
            }

            onProgress(downloaded, totalBytes, 0L)
            return downloaded
        }
    }

    private suspend fun downloadSegmented(
        url: String,
        tempFile: File,
        totalBytes: Long,
        segments: Int,
        etag: String?,
        bufferSize: Int,
        limiter: BandwidthLimiter,
        isPausedOrCancelled: () -> Boolean,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Long = coroutineScope {
        val parentDir = tempFile.parentFile ?: throw IOException("Missing temp parent directory")
        parentDir.mkdirs()
        val parentCanonicalPrefix = parentDir.canonicalPath + File.separator

        val chunkSize = totalBytes / segments
        val totalDownloaded = AtomicLong(0L)
        val lastEmitTime = AtomicLong(System.currentTimeMillis())
        val windowBytes = AtomicLong(0L)

        val segFiles = (0 until segments).map { idx ->
            val seg = File(parentDir, "${tempFile.name}.seg_$idx")
            if (!seg.canonicalPath.startsWith(parentCanonicalPrefix)) {
                throw IOException("Segment path escaped temp directory")
            }
            seg
        }

        val perSegBuffer = (bufferSize / segments).coerceIn(8 * 1024, 64 * 1024)

        val jobs = (0 until segments).map { idx ->
            val start = idx * chunkSize
            val end = if (idx == segments - 1) totalBytes - 1 else (start + chunkSize - 1)
            val segFile = segFiles[idx]
            val expectedSegSize = (end - start) + 1

            async(Dispatchers.IO) {
                var existing = if (segFile.exists()) segFile.length() else 0L
                if (existing > expectedSegSize) {
                    segFile.delete()
                    existing = 0L
                }
                totalDownloaded.addAndGet(existing)
                if (existing == expectedSegSize) return@async

                val reqStart = start + existing
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=$reqStart-$end")
                    .get()
                if (!etag.isNullOrBlank()) {
                    reqBuilder.header("If-Range", etag)
                }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code != 206) {
                        throw IOException("Server refused range segment $idx (HTTP ${resp.code})")
                    }
                    val actualStart = parseContentRangeStart(resp.header("Content-Range"))
                    if (actualStart != null && actualStart != reqStart) {
                        throw IOException("Mismatched Content-Range start for segment $idx ($actualStart != $reqStart)")
                    }
                    val body = resp.body ?: throw IOException("Empty segment body")
                    val buffer = ByteArray(perSegBuffer)
                    FileOutputStream(segFile, existing > 0L).use { out ->
                        body.byteStream().use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                if (isPausedOrCancelled()) {
                                    out.flush()
                                    throw PausedSignalException(totalDownloaded.get())
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                val currentTotal = totalDownloaded.addAndGet(read.toLong())
                                val win = windowBytes.addAndGet(read.toLong())

                                limiter.awaitIfNeeded(read)

                                val now = System.currentTimeMillis()
                                val prev = lastEmitTime.get()
                                if (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastEmitTime.compareAndSet(prev, now)) {
                                    val elapsed = (now - prev).coerceAtLeast(1L)
                                    val speed = (win * 1000L) / elapsed
                                    windowBytes.set(0L)
                                    onProgress(currentTotal, totalBytes, speed)
                                }
                            }
                            out.flush()
                        }
                    }
                }
            }
        }

        jobs.awaitAll()

        segFiles.forEachIndexed { idx, segFile ->
            val start = idx * chunkSize
            val end = if (idx == segments - 1) totalBytes - 1 else (start + chunkSize - 1)
            val expectedSegSize = (end - start) + 1
            if (!segFile.exists() || segFile.length() != expectedSegSize) {
                throw IOException("Segment $idx incomplete (${segFile.length()} != $expectedSegSize)")
            }
        }

        // Merge sequentially into tempFile
        val mergeBuffer = ByteArray(64 * 1024)
        FileOutputStream(tempFile, false).use { out ->
            segFiles.forEach { segFile ->
                FileInputStream(segFile).use { input ->
                    var read = input.read(mergeBuffer)
                    while (read != -1) {
                        out.write(mergeBuffer, 0, read)
                        read = input.read(mergeBuffer)
                    }
                }
            }
            out.flush()
        }
        segFiles.forEach { it.delete() }

        onProgress(tempFile.length(), totalBytes, 0L)
        tempFile.length()
    }

    internal fun parseValidContentLength(raw: String?): Long {
        if (raw.isNullOrBlank()) return -1L
        val parsed = raw.trim().toLongOrNull() ?: return -1L
        return if (parsed >= 0L) parsed else -1L
    }

    internal fun parseContentRangeStart(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE).find(header.trim())
        return match?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    internal fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val total = header.substringAfterLast('/').trim()
        if (total == "*") return null
        return total.toLongOrNull()?.takeIf { it >= 0L }
    }

    private fun validateResponseCode(resp: Response) {
        if (resp.isSuccessful) return
        val code = resp.code
        when (code) {
            429, 503 -> {
                val retryAfter = resp.header("Retry-After")?.toIntOrNull() ?: 5
                throw RetryAfterHttpException(code, retryAfter, "HTTP $code: Server rate limit")
            }
            400, 401, 403, 404, 410, 416, 451 -> {
                throw NonRetryableHttpException(code, "HTTP $code: ${resp.message.ifBlank { "Request rejected" }}")
            }
            else -> throw IOException("HTTP $code: ${resp.message}")
        }
    }

    private fun moveSafely(source: File, destination: File) {
        if (source.renameTo(destination)) return
        FileInputStream(source).use { input ->
            FileOutputStream(destination).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
                output.flush()
            }
        }
        source.delete()
    }

    private class PausedSignalException(val downloadedBytes: Long) : Exception()
    private class RetryAfterHttpException(val code: Int, val retryAfterSeconds: Int, message: String) : IOException(message)
    private class NonRetryableHttpException(val code: Int, message: String) : IOException(message)
}
