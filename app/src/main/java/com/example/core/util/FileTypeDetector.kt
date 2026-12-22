package com.example.core.util

import com.example.domain.model.DownloadCategory

object FileTypeDetector {

    private val PDF_EXT = setOf("pdf")
    private val DOC_EXT = setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "csv", "txt", "rtf", "md", "epub", "mobi", "djvu", "json", "xml")
    private val VIDEO_EXT = setOf("mp4", "webm", "mkv", "mov", "avi", "m4v", "3gp", "flv", "ts")
    private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma")
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic", "heif", "avif")
    private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "iso")
    private val APP_EXT = setOf("apk", "xapk", "apks", "aab")

    fun detectCategory(
        filename: String,
        mimeType: String? = null,
        signature: String? = null,
    ): DownloadCategory {
        val ext = filename.substringAfterLast('.', "").lowercase()
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()

        // Signature takes highest priority for PDF/media/image reliability
        when (signature) {
            "pdf" -> return DownloadCategory.PDF_BOOKS
            "png", "jpeg", "gif", "webp" -> return DownloadCategory.IMAGES
            "mp3", "flac", "ogg", "wav" -> return DownloadCategory.MUSIC
            "webm_mkv" -> return DownloadCategory.VIDEOS
            "rar", "7z", "gz" -> return DownloadCategory.ARCHIVES
        }

        return when {
            ext in PDF_EXT || mime == "application/pdf" -> DownloadCategory.PDF_BOOKS
            ext in APP_EXT || mime == "application/vnd.android.package-archive" -> DownloadCategory.APPLICATIONS
            ext in ARCHIVE_EXT || mime.contains("zip") || mime.contains("rar") || mime.contains("7z") || mime.contains("gzip") -> {
                if (ext == "epub") DownloadCategory.DOCUMENTS else DownloadCategory.ARCHIVES
            }
            ext in VIDEO_EXT || mime.startsWith("video/") -> DownloadCategory.VIDEOS
            ext in AUDIO_EXT || mime.startsWith("audio/") -> DownloadCategory.MUSIC
            ext in IMAGE_EXT || mime.startsWith("image/") -> DownloadCategory.IMAGES
            ext in DOC_EXT || mime.startsWith("text/") || mime.contains("document") || mime.contains("sheet") || mime.contains("presentation") || mime == "application/epub+zip" -> DownloadCategory.DOCUMENTS
            else -> DownloadCategory.OTHER
        }
    }

    fun resolveMimeType(filename: String, headerMime: String?): String {
        val cleanHeader = headerMime?.substringBefore(';')?.trim()?.lowercase()
        if (!cleanHeader.isNullOrBlank() && cleanHeader != "application/octet-stream") {
            return cleanHeader
        }
        return when (filename.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "epub" -> "application/epub+zip"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "apk" -> "application/vnd.android.package-archive"
            "txt" -> "text/plain"
            "csv" -> "text/csv"
            "json" -> "application/json"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> "application/octet-stream"
        }
    }
}
