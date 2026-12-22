package com.example

import com.example.core.security.FilenameSanitizer
import com.example.download.DownloadExecutionRequest
import com.example.download.DownloadExecutionResult
import com.example.download.HttpDownloadExecutor
import com.example.network.HttpClientProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class DownloadEngineIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: HttpServer
    private var port: Int = 0
    private val retryCounter = AtomicInteger(0)

    private val smallPayload = "%PDF-1.7\nDownloadX Pro real HTTP test payload!".toByteArray()
    private val largePayload = ByteArray(768 * 1024) { idx -> (idx % 251).toByte() }

    @Before
    fun setUp() {
        retryCounter.set(0)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port

        // Small file with Accept-Ranges
        server.createContext("/small.pdf") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/pdf")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", smallPayload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            exchange.sendResponseHeaders(200, smallPayload.size.toLong())
            exchange.responseBody.use { it.write(smallPayload) }
        }

        // Large file supporting HTTP Range (206 Partial Content)
        server.createContext("/large_range.bin") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            exchange.responseHeaders.add("ETag", "\"etag-large-v1\"")

            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", largePayload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }

            val rangeHeader = exchange.requestHeaders.getFirst("Range")
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val spec = rangeHeader.removePrefix("bytes=").split("-")
                val start = spec[0].toInt()
                val end = spec.getOrNull(1)?.takeIf { it.isNotBlank() }?.toInt() ?: (largePayload.size - 1)
                val slice = largePayload.copyOfRange(start, end + 1)
                exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${largePayload.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.sendResponseHeaders(200, largePayload.size.toLong())
                exchange.responseBody.use { it.write(largePayload) }
            }
        }

        // Server that ignores Range header and returns 200 OK
        server.createContext("/no_range.bin") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.responseHeaders.add("Accept-Ranges", "none")
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", smallPayload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            exchange.sendResponseHeaders(200, smallPayload.size.toLong())
            exchange.responseBody.use { it.write(smallPayload) }
        }

        // Redirect 302 -> /small.pdf
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:$port/small.pdf")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }

        // 404 Not Found
        server.createContext("/missing.pdf") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }

        // 429 Retry-After then 200
        server.createContext("/flaky.pdf") { exchange ->
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Type", "application/pdf")
                exchange.responseHeaders.add("Content-Length", smallPayload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            if (retryCounter.incrementAndGet() == 1) {
                exchange.responseHeaders.add("Retry-After", "1")
                exchange.sendResponseHeaders(429, -1)
                exchange.close()
            } else {
                exchange.responseHeaders.add("Content-Type", "application/pdf")
                exchange.sendResponseHeaders(200, smallPayload.size.toLong())
                exchange.responseBody.use { it.write(smallPayload) }
            }
        }

        // Multi-hop redirect chain: /chain1 -> /chain2 -> /small.pdf
        server.createContext("/chain1") { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:$port/chain2")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/chain2") { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:$port/small.pdf")
            exchange.sendResponseHeaders(301, -1)
            exchange.close()
        }

        // Redirect loop (> 8 hops)
        server.createContext("/loop") { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:$port/loop")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }

        // Invalid Content-Length header (negative / chunked)
        server.createContext("/invalid_length.pdf") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/pdf")
            exchange.responseHeaders.add("Content-Length", "not-a-number")
            if (exchange.requestMethod == "HEAD") {
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            // Chunked transfer encoding (0 length arg to sendResponseHeaders)
            exchange.responseHeaders.set("Content-Length", "-5")
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { it.write(smallPayload) }
        }

        // Returns mismatched Content-Range on first resume attempt, then full 200 on retry
        val mismatchCounter = AtomicInteger(0)
        server.createContext("/mismatch_range.bin") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", smallPayload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            val range = exchange.requestHeaders.getFirst("Range")
            if (range != null && !range.startsWith("bytes=0-0") && mismatchCounter.incrementAndGet() == 1) {
                // Intentionally return wrong start offset 0 instead of requested offset
                exchange.responseHeaders.add("Content-Range", "bytes 0-${smallPayload.size - 1}/${smallPayload.size}")
                exchange.sendResponseHeaders(206, smallPayload.size.toLong())
                exchange.responseBody.use { it.write(smallPayload) }
            } else if (range == "bytes=0-0") {
                exchange.responseHeaders.add("Content-Range", "bytes 0-0/${smallPayload.size}")
                exchange.sendResponseHeaders(206, 1)
                exchange.responseBody.use { it.write(smallPayload.copyOfRange(0, 1)) }
            } else {
                exchange.sendResponseHeaders(200, smallPayload.size.toLong())
                exchange.responseBody.use { it.write(smallPayload) }
            }
        }

        // If-Range mismatch: server returns full HTTP 200 with updated content
        server.createContext("/if_range_changed.pdf") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/pdf")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            exchange.responseHeaders.add("ETag", "\"etag-v2\"")
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", smallPayload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            val ifRange = exchange.requestHeaders.getFirst("If-Range")
            val range = exchange.requestHeaders.getFirst("Range")
            if (range != null && ifRange != null && ifRange != "\"etag-v2\"") {
                // File changed: ignore Range and return complete 200 OK
                exchange.sendResponseHeaders(200, smallPayload.size.toLong())
                exchange.responseBody.use { it.write(smallPayload) }
            } else {
                exchange.sendResponseHeaders(200, smallPayload.size.toLong())
                exchange.responseBody.use { it.write(smallPayload) }
            }
        }

        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `downloads small pdf and verifies magic bytes and sha256`() = runTest {
        val dir = tempFolder.newFolder("small")
        val tempFile = File(dir, "small.part")
        val executor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = false))

        val result = executor.execute(
            DownloadExecutionRequest(
                taskId = 1,
                url = "http://127.0.0.1:$port/small.pdf",
                tempFile = tempFile,
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                maxRetries = 1
            )
        )

        assertTrue(result is DownloadExecutionResult.Success)
        val ok = result as DownloadExecutionResult.Success
        assertEquals("small.pdf", ok.filename)
        assertTrue(ok.signatureVerified)
        assertArrayEquals(smallPayload, ok.finalFile.readBytes())
        assertFalse(tempFile.exists())
    }

    @Test
    fun `downloads large file using segmented http range and merges accurately`() = runTest {
        val dir = tempFolder.newFolder("large")
        val tempFile = File(dir, "large.part")
        val executor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = false))

        val result = executor.execute(
            DownloadExecutionRequest(
                taskId = 2,
                url = "http://127.0.0.1:$port/large_range.bin",
                tempFile = tempFile,
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                connectionsPerFile = 4,
                maxRetries = 1
            )
        )

        assertTrue(result is DownloadExecutionResult.Success)
        val ok = result as DownloadExecutionResult.Success
        assertTrue(ok.supportsRange)
        assertEquals(4, ok.segmentsUsed)
        assertEquals(largePayload.size.toLong(), ok.finalFile.length())
        assertArrayEquals(largePayload, ok.finalFile.readBytes())
    }

    @Test
    fun `resumes interrupted partial download cleanly without corruption`() = runTest {
        val dir = tempFolder.newFolder("resume")
        val tempFile = File(dir, "resume.part")
        // Write first 200 KB of the file as if interrupted earlier
        tempFile.writeBytes(largePayload.copyOfRange(0, 200 * 1024))

        val executor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = false))
        val result = executor.execute(
            DownloadExecutionRequest(
                taskId = 3,
                url = "http://127.0.0.1:$port/large_range.bin",
                tempFile = tempFile,
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                existingBytes = tempFile.length(),
                knownEtag = "\"etag-large-v1\"",
                connectionsPerFile = 4,
                maxRetries = 1
            )
        )

        assertTrue(result is DownloadExecutionResult.Success)
        val ok = result as DownloadExecutionResult.Success
        assertArrayEquals(largePayload, ok.finalFile.readBytes())
    }

    @Test
    fun `handles non-range server, redirects, duplicate filenames, and 404 errors`() = runTest {
        val dir = tempFolder.newFolder("misc")
        val executor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = false))

        // Non-range server fallback
        val nonRange = executor.execute(
            DownloadExecutionRequest(
                taskId = 4,
                url = "http://127.0.0.1:$port/no_range.bin",
                tempFile = File(dir, "nr.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                connectionsPerFile = 4
            )
        )
        assertTrue(nonRange is DownloadExecutionResult.Success)
        assertEquals(1, (nonRange as DownloadExecutionResult.Success).segmentsUsed)

        // Redirect + duplicate numbering
        File(dir, "small.pdf").writeText("existing")
        val redir = executor.execute(
            DownloadExecutionRequest(
                taskId = 5,
                url = "http://127.0.0.1:$port/redirect",
                tempFile = File(dir, "r.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) }
            )
        )
        assertTrue(redir is DownloadExecutionResult.Success)
        assertEquals("small (1).pdf", (redir as DownloadExecutionResult.Success).filename)

        // 404 fails cleanly without marking complete
        val missing = executor.execute(
            DownloadExecutionRequest(
                taskId = 6,
                url = "http://127.0.0.1:$port/missing.pdf",
                tempFile = File(dir, "m.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                maxRetries = 3
            )
        )
        assertTrue(missing is DownloadExecutionResult.Failure)
    }

    @Test
    fun `retries on HTTP 429 Retry-After and paused download is not marked complete`() = runTest {
        val dir = tempFolder.newFolder("retry_pause")
        val executor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = false))

        val retried = executor.execute(
            DownloadExecutionRequest(
                taskId = 7,
                url = "http://127.0.0.1:$port/flaky.pdf",
                tempFile = File(dir, "flaky.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                maxRetries = 2,
                retryDelaySeconds = 1
            )
        )
        assertTrue(retried is DownloadExecutionResult.Success)
        assertTrue(retryCounter.get() >= 2)

        val paused = executor.execute(
            DownloadExecutionRequest(
                taskId = 8,
                url = "http://127.0.0.1:$port/small.pdf",
                tempFile = File(dir, "paused.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                isPausedOrCancelled = { true }
            )
        )
        assertTrue(paused is DownloadExecutionResult.Paused)
    }

    @Test
    fun `follows multi-hop redirect chain, rejects loops, and blocks private redirect when enabled`() = runTest {
        val dir = tempFolder.newFolder("redirects")
        val localClient = HttpClientProvider.createClient(10, 15, blockPrivateIps = false)
        val localExecutor = HttpDownloadExecutor(localClient)

        val chain = localExecutor.execute(
            DownloadExecutionRequest(
                taskId = 9,
                url = "http://127.0.0.1:$port/chain1",
                tempFile = File(dir, "chain.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                maxRetries = 0
            )
        )
        assertTrue(chain is DownloadExecutionResult.Success)
        assertArrayEquals(smallPayload, (chain as DownloadExecutionResult.Success).finalFile.readBytes())

        val loop = localExecutor.execute(
            DownloadExecutionRequest(
                taskId = 10,
                url = "http://127.0.0.1:$port/loop",
                tempFile = File(dir, "loop.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                maxRetries = 0
            )
        )
        assertTrue(loop is DownloadExecutionResult.Failure)
        assertTrue((loop as DownloadExecutionResult.Failure).errorMessage.contains("redirects", ignoreCase = true))

        val strictExecutor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = true))
        val blocked = strictExecutor.execute(
            DownloadExecutionRequest(
                taskId = 11,
                url = "http://127.0.0.1:$port/redirect",
                tempFile = File(dir, "blocked.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                maxRetries = 0
            )
        )
        assertTrue(blocked is DownloadExecutionResult.Failure)
        assertTrue((blocked as DownloadExecutionResult.Failure).errorMessage.contains("blocked", ignoreCase = true))
    }

    @Test
    fun `handles invalid Content-Length, mismatched Content-Range recovery, and If-Range fallback`() = runTest {
        val dir = tempFolder.newFolder("edge_cases")
        val executor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = false))

        // Invalid Content-Length helpers
        assertEquals(-1L, executor.parseValidContentLength("not-a-number"))
        assertEquals(-1L, executor.parseValidContentLength("-100"))
        assertEquals(2048L, executor.parseValidContentLength("2048"))
        assertEquals(128L, executor.parseContentRangeStart("bytes 128-255/512"))
        assertEquals(512L, executor.parseContentRangeTotal("bytes 128-255/512"))

        // Download with invalid/missing Content-Length via chunked body
        val chunked = executor.execute(
            DownloadExecutionRequest(
                taskId = 12,
                url = "http://127.0.0.1:$port/invalid_length.pdf",
                tempFile = File(dir, "chunked.part"),
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                maxRetries = 1
            )
        )
        assertTrue(chunked is DownloadExecutionResult.Success)
        assertArrayEquals(smallPayload, (chunked as DownloadExecutionResult.Success).finalFile.readBytes())

        // Mismatched Content-Range start must delete corrupt partial and retry cleanly from 0
        val mismatchTemp = File(dir, "mismatch.part")
        mismatchTemp.writeBytes(smallPayload.copyOfRange(0, 10))
        val recovered = executor.execute(
            DownloadExecutionRequest(
                taskId = 13,
                url = "http://127.0.0.1:$port/mismatch_range.bin",
                tempFile = mismatchTemp,
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                existingBytes = mismatchTemp.length(),
                maxRetries = 2,
                retryDelaySeconds = 1
            )
        )
        assertTrue(recovered is DownloadExecutionResult.Success)
        assertArrayEquals(smallPayload, (recovered as DownloadExecutionResult.Success).finalFile.readBytes())

        // If-Range mismatch returns 200 OK -> overwrites cleanly with updated file
        val ifRangeTemp = File(dir, "ifrange.part")
        ifRangeTemp.writeBytes(ByteArray(12) { 0x41 })
        val ifRangeRes = executor.execute(
            DownloadExecutionRequest(
                taskId = 14,
                url = "http://127.0.0.1:$port/if_range_changed.pdf",
                tempFile = ifRangeTemp,
                targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                existingBytes = ifRangeTemp.length(),
                knownEtag = "\"etag-old-v1\"",
                maxRetries = 1
            )
        )
        assertTrue(ifRangeRes is DownloadExecutionResult.Success)
        assertArrayEquals(smallPayload, (ifRangeRes as DownloadExecutionResult.Success).finalFile.readBytes())
    }

    @Test
    fun `cleanupSegmentsFor deletes orphaned segment files cleanly`() {
        val dir = tempFolder.newFolder("cleanup")
        val tempFile = File(dir, "movie.part").apply { writeText("base") }
        val seg0 = File(dir, "movie.part.seg_0").apply { writeText("a") }
        val seg1 = File(dir, "movie.part.seg_1").apply { writeText("b") }
        val unrelated = File(dir, "other.part.seg_0").apply { writeText("keep") }

        HttpDownloadExecutor.cleanupSegmentsFor(tempFile)

        assertFalse(seg0.exists())
        assertFalse(seg1.exists())
        assertTrue(unrelated.exists())
    }
}
