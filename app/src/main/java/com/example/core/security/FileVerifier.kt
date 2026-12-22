package com.example.core.security

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class FileVerificationResult(
    val exists: Boolean,
    val actualSize: Long,
    val sha256: String?,
    val detectedSignature: String?,
    val signatureMatchesExtension: Boolean,
)

object FileVerifier {

    fun computeSha256(file: File, bufferSize: Int = 64 * 1024): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(bufferSize)
        FileInputStream(file).use { input ->
            var read = input.read(buffer)
            while (read != -1) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun detectSignature(file: File): String? {
        if (!file.exists() || file.length() == 0L) return null
        val header = ByteArray(16)
        val bytesRead = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        if (bytesRead <= 0) return null
        return detectSignatureFromBytes(header.copyOf(bytesRead))
    }

    fun detectSignatureFromBytes(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        fun matches(vararg sig: Int, offset: Int = 0): Boolean {
            if (bytes.size < offset + sig.size) return false
            return sig.indices.all { i -> (bytes[offset + i].toInt() and 0xFF) == sig[i] }
        }
        return when {
            matches(0x25, 0x50, 0x44, 0x46) -> "pdf" // %PDF
            matches(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> "png"
            matches(0xFF, 0xD8, 0xFF) -> "jpeg"
            matches(0x47, 0x49, 0x46, 0x38) -> "gif"
            matches(0x52, 0x49, 0x46, 0x46) && bytes.size >= 12 &&
                matches(0x57, 0x45, 0x42, 0x50, offset = 8) -> "webp"
            matches(0x52, 0x49, 0x46, 0x46) && bytes.size >= 12 &&
                matches(0x57, 0x41, 0x56, 0x45, offset = 8) -> "wav"
            matches(0x50, 0x4B, 0x03, 0x04) || matches(0x50, 0x4B, 0x05, 0x06) -> "zip" // zip/apk/docx/epub/xlsx
            matches(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07) -> "rar"
            matches(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> "7z"
            matches(0x1F, 0x8B) -> "gz"
            matches(0x66, 0x74, 0x79, 0x70, offset = 4) -> "mp4" // MP4/M4A ISO BMFF
            matches(0x1A, 0x45, 0xDF, 0xA3) -> "webm_mkv"
            matches(0x49, 0x44, 0x33) || matches(0xFF, 0xFB) || matches(0xFF, 0xF3) -> "mp3"
            matches(0x66, 0x4C, 0x61, 0x43) -> "flac"
            matches(0x4F, 0x67, 0x67, 0x53) -> "ogg"
            matches(0xD0, 0xCF, 0x11, 0xE0) -> "ole2" // doc/xls/ppt
            matches(0x3C, 0x21, 0x44, 0x4F) || matches(0x3C, 0x68, 0x74, 0x6D) -> "html"
            else -> null
        }
    }

    fun verify(file: File, expectedSize: Long = -1L): FileVerificationResult {
        if (!file.exists()) {
            return FileVerificationResult(false, 0L, null, null, false)
        }
        val actualSize = file.length()
        val ext = file.extension.lowercase()
        val signature = detectSignature(file)
        val matches = checkSignatureMatchesExtension(ext, signature)
        val hash = runCatching { computeSha256(file) }.getOrNull()
        val sizeOk = expectedSize <= 0L || actualSize == expectedSize
        return FileVerificationResult(
            exists = true,
            actualSize = actualSize,
            sha256 = hash,
            detectedSignature = signature,
            signatureMatchesExtension = matches && sizeOk
        )
    }

    fun checkSignatureMatchesExtension(ext: String, signature: String?): Boolean {
        if (signature == null) return true // Unknown binary/text format — cannot contradict
        if (signature == "html" && ext !in setOf("html", "htm")) return false // Got HTML error page instead of file!
        return when (ext) {
            "pdf" -> signature == "pdf"
            "png" -> signature == "png"
            "jpg", "jpeg" -> signature == "jpeg"
            "gif" -> signature == "gif"
            "webp" -> signature == "webp"
            "wav" -> signature == "wav"
            "zip", "apk", "xapk", "epub", "docx", "xlsx", "pptx", "odt", "ods" -> signature == "zip"
            "rar" -> signature == "rar"
            "7z" -> signature == "7z"
            "gz", "tgz" -> signature == "gz"
            "mp4", "m4v", "m4a", "mov", "3gp" -> signature == "mp4"
            "webm", "mkv" -> signature == "webm_mkv"
            "mp3" -> signature == "mp3"
            "flac" -> signature == "flac"
            "ogg", "opus" -> signature == "ogg"
            else -> true
        }
    }
}
