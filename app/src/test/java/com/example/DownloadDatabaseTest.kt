package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.BookmarkRepository
import com.example.data.repository.DownloadRepository
import com.example.database.DownloadXDatabase
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadPriority
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadDatabaseTest {

    private lateinit var database: DownloadXDatabase
    private lateinit var repository: DownloadRepository
    private lateinit var bookmarkRepository: BookmarkRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DownloadXDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DownloadRepository(database.downloadDao())
        bookmarkRepository = BookmarkRepository(database.bookmarkDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `persists download tasks, updates progress, retries failed, and handles folders`() = runTest {
        val id = repository.insert(
            DownloadTask(
                url = "https://example.com/guide.pdf",
                filename = "guide.pdf",
                mimeType = "application/pdf",
                category = DownloadCategory.PDF_BOOKS,
                destination = "/tmp/guide.pdf",
                status = DownloadStatus.QUEUED
            )
        )
        assertTrue(id > 0L)

        repository.updateProgress(id, 512L, 1024L, 128L, DownloadStatus.DOWNLOADING)
        val downloading = repository.getTask(id)
        assertNotNull(downloading)
        assertEquals(512L, downloading?.downloadedBytes)
        assertEquals(DownloadStatus.DOWNLOADING, downloading?.status)

        repository.updateStatus(id, DownloadStatus.FAILED, "Network reset")
        repository.retryAllFailed()
        assertEquals(DownloadStatus.QUEUED, repository.getTask(id)?.status)

        repository.updateFolder(id, "Engineering Books")
        assertEquals("Engineering Books", repository.getTask(id)?.folderName)

        repository.updatePriorityAndOrder(id, DownloadPriority.HIGH, 250)
        val updated = repository.getTask(id)
        assertEquals(DownloadPriority.HIGH, updated?.priority)
        assertEquals(250, updated?.queueOrder)

        val dup = repository.findByUrl("https://example.com/guide.pdf")
        assertNotNull(dup)
        assertEquals(id, dup?.id)
    }

    @Test
    fun `bookmark repository inserts and removes bookmarks`() = runTest {
        val id = bookmarkRepository.addBookmark("Example", "https://example.com")
        val list = bookmarkRepository.bookmarks.first()
        assertEquals(1, list.size)
        assertEquals("Example", list.first().title)

        bookmarkRepository.removeBookmark(id)
        assertTrue(bookmarkRepository.bookmarks.first().isEmpty())
    }
}
