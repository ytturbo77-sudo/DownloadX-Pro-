package com.example

import com.example.core.security.FilenameSanitizer
import com.example.core.security.UrlInvalidReason
import com.example.core.security.UrlValidationResult
import com.example.core.security.UrlValidator
import com.example.download.DownloadExecutionRequest
import com.example.download.DownloadExecutionResult
import com.example.download.HttpDownloadExecutor
import com.example.network.HttpClientProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress

class SecurityAndConcurrencyReliabilityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: HttpServer
    private var port: Int = 0
    private val payload = "%PDF-1.7\nConcurrent lock safety test data!".toByteArray()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port
        server.createContext("/shared.pdf") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/pdf")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", payload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            // Slight delay to encourage overlapping concurrent execution attempts
            Thread.sleep(50L)
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `extractUrls finds unique http and https urls and trims trailing punctuation`() {
        val text = """
            Check out https://example.com/books/guide.pdf, and also
            http://cdn.example.org/files/archive.zip!
            Duplicate: https://example.com/books/guide.pdf.
            Ignore ftp://files.example.com/nope.bin
        """.trimIndent()

        val extracted = UrlValidator.extractUrls(text)
        assertEquals(
            listOf(
                "https://example.com/books/guide.pdf",
                "http://cdn.example.org/files/archive.zip"
            ),
            extracted
        )
    }

    @Test
    fun `url validator blocks ipv4-mapped ipv6 and unspecified addresses`() {
        val mappedLoopback = UrlValidator.validate("http://[::ffff:127.0.0.1]/secret", blockPrivateIps = true)
        assertTrue(mappedLoopback is UrlValidationResult.Invalid)
        assertEquals(UrlInvalidReason.PRIVATE_OR_LOCAL_HOST, (mappedLoopback as UrlValidationResult.Invalid).reason)

        val mappedLan = UrlValidator.validate("http://[::ffff:192.168.1.5]/config", blockPrivateIps = true)
        assertTrue(mappedLan is UrlValidationResult.Invalid)
        assertEquals(UrlInvalidReason.PRIVATE_OR_LOCAL_HOST, (mappedLan as UrlValidationResult.Invalid).reason)

        val unspecified = UrlValidator.validate("http://[::]/admin", blockPrivateIps = true)
        assertTrue(unspecified is UrlValidationResult.Invalid)
        assertEquals(UrlInvalidReason.PRIVATE_OR_LOCAL_HOST, (unspecified as UrlValidationResult.Invalid).reason)
    }

    @Test
    fun `concurrent executions against the same tempFile are serialized cleanly by mutex`() = runTest {
        val dir = tempFolder.newFolder("mutex")
        val sharedTemp = File(dir, "same.part")
        val executor = HttpDownloadExecutor(HttpClientProvider.createClient(10, 15, blockPrivateIps = false))

        val results = listOf(1L, 2L).map { id ->
            async {
                executor.execute(
                    DownloadExecutionRequest(
                        taskId = id,
                        url = "http://127.0.0.1:$port/shared.pdf",
                        tempFile = sharedTemp,
                        targetFileProvider = { name, _, _ -> FilenameSanitizer.ensureUniqueFile(dir, name) },
                        maxRetries = 1
                    )
                )
            }
        }.awaitAll()

        assertTrue(results.all { it is DownloadExecutionResult.Success })
        results.filterIsInstance<DownloadExecutionResult.Success>().forEach { ok ->
            assertArrayEquals(payload, ok.finalFile.readBytes())
        }
    }
}
