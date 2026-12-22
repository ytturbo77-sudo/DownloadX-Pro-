package com.example.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PdfInfo(
    val pageCount: Int,
    val title: String,
    val sizeBytes: Long,
)

object PdfMetadataReader {

    suspend fun readInfo(file: File): PdfInfo? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead()) return@withContext null
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    PdfInfo(
                        pageCount = renderer.pageCount,
                        title = file.nameWithoutExtension,
                        sizeBytes = file.length()
                    )
                }
            }
        }.getOrNull()
    }

    suspend fun renderThumbnail(
        file: File,
        pageIndex: Int = 0,
        targetWidth: Int = 240,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead()) return@withContext null
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return@withContext null
                    val safeIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
                    renderer.openPage(safeIndex).use { page ->
                        val ratio = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.4f
                        val width = targetWidth.coerceAtLeast(80)
                        val height = (width * ratio).toInt().coerceAtLeast(80)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }.getOrNull()
    }
}
