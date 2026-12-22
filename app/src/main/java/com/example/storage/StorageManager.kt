package com.example.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.core.security.FilenameSanitizer
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.domain.model.StorageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

class StorageManager(private val context: Context) {

    fun getDownloadsRoot(): File {
        val external = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val root = external ?: File(context.filesDir, "downloads")
        if (!root.exists()) {
            root.mkdirs()
        }
        return root
    }

    fun getCategoryDirectory(category: DownloadCategory, autoCategorize: Boolean): File {
        val root = getDownloadsRoot()
        if (!autoCategorize) return root
        val subName = when (category) {
            DownloadCategory.PDF_BOOKS -> "PDF"
            DownloadCategory.DOCUMENTS -> "Documents"
            DownloadCategory.VIDEOS -> "Videos"
            DownloadCategory.MUSIC -> "Music"
            DownloadCategory.IMAGES -> "Images"
            DownloadCategory.ARCHIVES -> "Archives"
            DownloadCategory.APPLICATIONS -> "Apps"
            DownloadCategory.OTHER -> "Other"
        }
        return File(root, subName).apply { if (!exists()) mkdirs() }
    }

    fun getTempDirectory(): File {
        return File(context.cacheDir, "dxp_temp").apply { if (!exists()) mkdirs() }
    }

    fun createTempFile(taskId: Long, filename: String): File {
        val tempName = FilenameSanitizer.makeTempFilename(taskId, filename)
        return File(getTempDirectory(), tempName)
    }

    fun allocateFinalFile(category: DownloadCategory, filename: String, autoCategorize: Boolean): File {
        val dir = getCategoryDirectory(category, autoCategorize)
        return FilenameSanitizer.ensureUniqueFile(dir, filename)
    }

    fun getDeviceStorageSpace(): Pair<Long, Long> {
        return runCatching {
            val path = getDownloadsRoot().absolutePath
            val stat = StatFs(path)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
    }

    fun computeStorageStats(tasks: List<DownloadTask>): StorageStats {
        val (total, available) = getDeviceStorageSpace()
        val completed = tasks.filter { it.status == DownloadStatus.COMPLETED }
        val byCategory = mutableMapOf<DownloadCategory, Long>()
        var totalDownloaded = 0L
        completed.forEach { task ->
            val file = File(task.destination)
            val size = if (file.exists()) file.length() else task.totalBytes.coerceAtLeast(0L)
            totalDownloaded += size
            byCategory[task.category] = (byCategory[task.category] ?: 0L) + size
        }
        val duplicateGroups = completed
            .filter { !it.checksum.isNullOrBlank() }
            .groupBy { it.checksum!! }
            .values
            .filter { it.size > 1 }
            .toList()
        return StorageStats(
            totalDeviceBytes = total,
            availableDeviceBytes = available,
            downloadedBytes = totalDownloaded,
            byCategory = byCategory,
            duplicateGroups = duplicateGroups
        )
    }

    fun getShareableUri(file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }

    fun buildOpenFileIntent(file: File, mimeType: String): Intent {
        val uri = getShareableUri(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildShareFileIntent(file: File, mimeType: String): Intent {
        val uri = getShareableUri(file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun exportToSafUri(sourceFile: File, targetUri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false
        runCatching {
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } != null
        }.getOrDefault(false)
    }

    suspend fun copyToSafTree(sourceFile: File, treeUriString: String, mimeType: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!sourceFile.exists()) return@withContext false
            runCatching {
                val treeUri = Uri.parse(treeUriString)
                val parent = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext false
                val existing = parent.findFile(sourceFile.name)
                existing?.delete()
                val doc = parent.createFile(mimeType.ifBlank { "application/octet-stream" }, sourceFile.name)
                    ?: return@withContext false
                context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } != null
            }.getOrDefault(false)
        }

    fun deleteFileQuietly(path: String): Boolean {
        if (path.isBlank()) return false
        return runCatching {
            val file = File(path)
            if (file.exists()) file.delete() else false
        }.getOrDefault(false)
    }
}
