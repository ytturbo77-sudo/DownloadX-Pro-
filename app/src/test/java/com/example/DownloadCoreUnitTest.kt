package com.example

import com.example.core.security.FileVerifier
import com.example.core.security.FilenameSanitizer
import com.example.core.security.UrlInvalidReason
import com.example.core.security.UrlValidationResult
import com.example.core.security.UrlValidator
import com.example.core.util.FileTypeDetector
import com.example.core.util.Formatters
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadCoreUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `url validator accepts valid http and https urls`() {
        val https = UrlValidator.validate("https://example.com/files/book.pdf")
        assertTrue(https is UrlValidationResult.Valid)
        assertTrue((https as UrlValidationResult.Valid).isHttps)
        assertEquals("example.com", https.host)

        val http = UrlValidator.validate("http://files.example.org/archive.zip")
        assertTrue(http is UrlValidationResult.Valid)
        assertFalse((http as UrlValidationResult.Valid).isHttps)
    }

    @Test
    fun `url validator blocks bad schemes and private addresses`() {
        val fileScheme = UrlValidator.validate("file:///etc/passwd")
        assertTrue(fileScheme is UrlValidationResult.Invalid)
        assertEquals(UrlInvalidReason.BAD_SCHEME, (fileScheme as UrlValidationResult.Invalid).reason)

        val jsScheme = UrlValidator.validate("javascript:alert(1)")
        assertTrue(jsScheme is UrlValidationResult.Invalid)

        val localhost = UrlValidator.validate("http://localhost:8080/secret.bin", blockPrivateIps = true)
        assertTrue(localhost is UrlValidationResult.Invalid)
        assertEquals(UrlInvalidReason.PRIVATE_OR_LOCAL_HOST, (localhost as UrlValidationResult.Invalid).reason)

        val privateIp = UrlValidator.validate("http://192.168.1.10/router.cfg", blockPrivateIps = true)
        assertTrue(privateIp is UrlValidationResult.Invalid)

        val loopback = UrlValidator.validate("http://127.0.0.1/data", blockPrivateIps = true)
        assertTrue(loopback is UrlValidationResult.Invalid)

        val allowedForTests = UrlValidator.validate("http://127.0.0.1:9000/data.bin", blockPrivateIps = false)
        assertTrue(allowedForTests is UrlValidationResult.Valid)
    }

    @Test
    fun `filename sanitizer parses content disposition and prevents traversal`() {
        val utf8Name = FilenameSanitizer.resolveFilename(
            url = "https://example.com/dl?id=42",
            contentDisposition = "attachment; filename*=UTF-8''My%20Guide%202026.pdf",
            mimeType = "application/pdf"
        )
        assertEquals("My Guide 2026.pdf", utf8Name)

        val safe = FilenameSanitizer.sanitize("../../evil:name*?.apk")
        assertFalse(safe.contains(".."))
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains(":"))
        assertFalse(safe.contains("*"))
        assertFalse(safe.contains("?"))
        assertTrue(safe.endsWith(".apk"))
    }

    @Test
    fun `filename sanitizer appends counter for duplicate files`() {
        val dir = tempFolder.newFolder("dups")
        File(dir, "report.pdf").writeText("first")
        val unique1 = FilenameSanitizer.ensureUniqueFile(dir, "report.pdf")
        assertEquals("report (1).pdf", unique1.name)
        unique1.writeText("second")
        val unique2 = FilenameSanitizer.ensureUniqueFile(dir, "report.pdf")
        assertEquals("report (2).pdf", unique2.name)
    }

    @Test
    fun `file type detector classifies categories and respects signatures`() {
        assertEquals(DownloadCategory.PDF_BOOKS, FileTypeDetector.detectCategory("book.pdf"))
        assertEquals(DownloadCategory.VIDEOS, FileTypeDetector.detectCategory("clip.mp4"))
        assertEquals(DownloadCategory.MUSIC, FileTypeDetector.detectCategory("track.flac"))
        assertEquals(DownloadCategory.IMAGES, FileTypeDetector.detectCategory("photo.webp"))
        assertEquals(DownloadCategory.ARCHIVES, FileTypeDetector.detectCategory("bundle.tar.gz"))
        assertEquals(DownloadCategory.APPLICATIONS, FileTypeDetector.detectCategory("tool.apk"))
        assertEquals(DownloadCategory.DOCUMENTS, FileTypeDetector.detectCategory("notes.epub"))
        assertEquals(DownloadCategory.PDF_BOOKS, FileTypeDetector.detectCategory("mystery.bin", signature = "pdf"))
    }

    @Test
    fun `file verifier detects html error page disguised as pdf`() {
        val dir = tempFolder.newFolder("verify")
        val fakePdf = File(dir, "book.pdf")
        fakePdf.writeText("<!DOCTYPE html><html><body>Error 403</body></html>")
        val fakeResult = FileVerifier.verify(fakePdf)
        assertFalse(fakeResult.signatureMatchesExtension)

        val realPdf = File(dir, "valid.pdf")
        realPdf.writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x37))
        val realResult = FileVerifier.verify(realPdf, expectedSize = 8L)
        assertTrue(realResult.signatureMatchesExtension)
        assertEquals(64, realResult.sha256?.length)
    }

    @Test
    fun `progress eta and byte formatters produce accurate output`() {
        val task = DownloadTask(
            url = "https://example.com/big.iso",
            filename = "big.iso",
            totalBytes = 1000L,
            downloadedBytes = 250L,
            currentSpeed = 50L,
            status = DownloadStatus.DOWNLOADING,
            destination = "/tmp/big.iso"
        )
        assertEquals(0.25f, task.progress, 0.001f)
        assertEquals(15L, task.etaSeconds)
        assertEquals("15s", Formatters.formatEta(task.etaSeconds))
        assertEquals("25%", Formatters.formatPercentage(task.progress))
        assertEquals("1.0 KB", Formatters.formatBytes(1024L))
        assertEquals("2.0 MB/s", Formatters.formatSpeed(2L * 1024L * 1024L))
    }
}
