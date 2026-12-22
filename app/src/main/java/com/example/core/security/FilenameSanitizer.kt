package com.example.core.security

import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object FilenameSanitizer {
    private val ILLEGAL_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val MULTI_UNDERSCORE = Regex("""_+""")
    private val CONTENT_DISPOSITION_UTF8 = Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE)
    private val CONTENT_DISPOSITION_BASIC = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
    private const val MAX_LENGTH = 180

    fun resolveFilename(
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null,
    ): String {
        val fromHeader = parseContentDisposition(contentDisposition)
        val fromUrl = runCatching {
            val path = URI(url).path.orEmpty()
            val segment = path.substringAfterLast('/')
            if (segment.isBlank()) null else URLDecoder.decode(segment, StandardCharsets.UTF_8.name())
        }.getOrNull()

        val raw = (fromHeader ?: fromUrl)?.takeIf { it.isNotBlank() } ?: "download_${System.currentTimeMillis()}"
        var sanitized = sanitize(raw)

        // Ensure extension if missing and mimeType maps cleanly
        if (!sanitized.contains('.') && !mimeType.isNullOrBlank()) {
            val ext = extensionForMime(mimeType)
            if (ext != null) {
                sanitized = "$sanitized.$ext"
            }
        }
        return sanitized
    }

    fun parseContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val utf8Match = CONTENT_DISPOSITION_UTF8.find(header)
        if (utf8Match != null) {
            return runCatching {
                URLDecoder.decode(utf8Match.groupValues[1].trim(), StandardCharsets.UTF_8.name())
            }.getOrNull()
        }
        val basicMatch = CONTENT_DISPOSITION_BASIC.find(header)
        return basicMatch?.groupValues?.getOrNull(1)?.trim()
    }

    fun sanitize(raw: String): String {
        var name = raw.replace('\\', '/').substringAfterLast('/').trim()
        name = name.replace("..", "")
        name = ILLEGAL_CHARS.replace(name, "_")
        name = MULTI_UNDERSCORE.replace(name, "_").trim('_', '.', ' ')
        if (name.isBlank()) {
            name = "download_file"
        }
        if (name.length > MAX_LENGTH) {
            val ext = name.substringAfterLast('.', "")
            if (ext.isNotEmpty() && ext.length <= 10 && name.contains('.')) {
                val base = name.substringBeforeLast('.').take(MAX_LENGTH - ext.length - 1)
                name = "$base.$ext"
            } else {
                name = name.take(MAX_LENGTH)
            }
        }
        return name
    }

    fun ensureUniqueFile(directory: File, filename: String): File {
        val cleanName = sanitize(filename)
        var candidate = File(directory, cleanName)
        if (!candidate.exists()) return candidate

        val dotIndex = cleanName.lastIndexOf('.')
        val base = if (dotIndex > 0) cleanName.substring(0, dotIndex) else cleanName
        val ext = if (dotIndex > 0) cleanName.substring(dotIndex) else ""

        var counter = 1
        while (candidate.exists()) {
            candidate = File(directory, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun makeTempFilename(taskId: Long, targetName: String): String {
        val safe = sanitize(targetName).take(80)
        return ".dxp_${taskId}_${safe}.part"
    }

    private fun extensionForMime(mimeType: String): String? {
        return when (mimeType.substringBefore(';').trim().lowercase()) {
            "application/pdf" -> "pdf"
            "application/epub+zip" -> "epub"
            "application/zip" -> "zip"
            "application/x-rar-compressed", "application/vnd.rar" -> "rar"
            "application/x-7z-compressed" -> "7z"
            "application/gzip" -> "gz"
            "application/vnd.android.package-archive" -> "apk"
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/x-matroska" -> "mkv"
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/x-m4a" -> "m4a"
            "audio/aac" -> "aac"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/flac" -> "flac"
            "audio/ogg" -> "ogg"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "text/plain" -> "txt"
            "text/csv" -> "csv"
            "application/json" -> "json"
            else -> null
        }
    }
}
