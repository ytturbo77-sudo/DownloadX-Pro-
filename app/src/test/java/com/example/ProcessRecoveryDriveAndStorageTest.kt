package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.preferences.SettingsDataStore
import com.example.data.repository.DownloadRepository
import com.example.database.DownloadXDatabase
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.download.DownloadQueueManager
import com.example.drive.DriveExportStatus
import com.example.drive.GoogleDriveResumableExportModule
import com.example.network.HttpClientProvider
import com.example.network.NetworkMonitor
import com.example.notifications.DownloadNotificationHelper
import com.example.storage.StorageManager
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProcessRecoveryDriveAndStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: DownloadXDatabase
    private lateinit var repository: DownloadRepository
    private lateinit var settingsDataStore: SettingsDataStore
    private lateinit var storageManager: StorageManager
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var notificationHelper: DownloadNotificationHelper

    private lateinit var driveServer: HttpServer
    private var drivePort: Int = 0
    private val uploadedStream = ByteArrayOutputStream()
    private val chunk2FaultInjected = AtomicInteger(0)

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, DownloadXDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DownloadRepository(database.downloadDao())
        settingsDataStore = SettingsDataStore(context)
        storageManager = StorageManager(context)
        networkMonitor = NetworkMonitor(context)
        notificationHelper = DownloadNotificationHelper(context)

        uploadedStream.reset()
        chunk2FaultInjected.set(0)
        driveServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        drivePort = driveServer.address.port

        driveServer.createContext("/upload/initiate") { exchange ->
            assertEquals("POST", exchange.requestMethod)
            val auth = exchange.requestHeaders.getFirst("Authorization")
            assertEquals("Bearer test-oauth-token", auth)
            exchange.requestBody.readBytes()
            exchange.responseHeaders.add("Location", "http://127.0.0.1:$drivePort/upload/session/abc")
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }

        driveServer.createContext("/upload/session/abc") { exchange ->
            val contentRange = exchange.requestHeaders.getFirst("Content-Range").orEmpty()
            val body = exchange.requestBody.readBytes()

            if (contentRange.startsWith("bytes */")) {
                // Status probe from client after simulated interruption
                val confirmedEnd = uploadedStream.size() - 1
                exchange.responseHeaders.add("Range", "bytes=0-$confirmedEnd")
                exchange.sendResponseHeaders(308, -1)
                exchange.close()
                return@createContext
            }

            val rangeMatch = Regex("""bytes (\d+)-(\d+)/(\d+)""").find(contentRange)
            val start = rangeMatch!!.groupValues[1].toInt()
            val end = rangeMatch.groupValues[2].toInt()
            val total = rangeMatch.groupValues[3].toInt()

            // Inject transient 503 on first attempt of second chunk to verify 308 resume recovery
            if (start > 0 && chunk2FaultInjected.incrementAndGet() == 1) {
                exchange.sendResponseHeaders(503, -1)
                exchange.close()
                return@createContext
            }

            if (start == uploadedStream.size()) {
                uploadedStream.write(body)
            }

            if (end + 1 < total) {
                exchange.responseHeaders.add("Range", "bytes=0-${uploadedStream.size() - 1}")
                exchange.sendResponseHeaders(308, -1)
                exchange.close()
            } else {
                val respBytes = """{"id":"drive-file-42"}""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(201, respBytes.size.toLong())
                exchange.responseBody.use { it.write(respBytes) }
            }
        }
        driveServer.start()
    }

    @After
    fun tearDown() {
        driveServer.stop(0)
        database.close()
    }

    @Test
    fun `drive export returns NotConfigured when token is null and Error for missing file`() = runTest {
        val client = HttpClientProvider.createClient(10, 15, blockPrivateIps = false)
        val unconfigured = GoogleDriveResumableExportModule(
            client = client,
            accessTokenProvider = { null },
            initiateUploadUrl = "http://127.0.0.1:$drivePort/upload/initiate"
        )
        assertFalse(unconfigured.isConfigured())

        val task = DownloadTask(
            id = 1L,
            url = "https://example.com/a.pdf",
            filename = "a.pdf",
            destination = "/nonexistent/path/a.pdf"
        )
        assertEquals(DriveExportStatus.NotConfigured, unconfigured.uploadFile(task))

        val configured = GoogleDriveResumableExportModule(
            client = client,
            accessTokenProvider = { "test-oauth-token" },
            accountEmailProvider = { "user@example.com" },
            initiateUploadUrl = "http://127.0.0.1:$drivePort/upload/initiate"
        )
        assertTrue(configured.isConfigured())
        assertTrue(configured.uploadFile(task) is DriveExportStatus.Error)
    }

    @Test
    fun `drive resumable uploader chunks file and recovers from HTTP 503 via 308 offset probe`() = runTest {
        val dir = tempFolder.newFolder("drive")
        val payload = ByteArray(600 * 1024) { idx -> (idx % 239).toByte() }
        val localFile = File(dir, "backup.zip").apply { writeBytes(payload) }

        val module = GoogleDriveResumableExportModule(
            client = HttpClientProvider.createClient(10, 15, blockPrivateIps = false),
            accessTokenProvider = { "test-oauth-token" },
            accountEmailProvider = { "user@example.com" },
            initiateUploadUrl = "http://127.0.0.1:$drivePort/upload/initiate",
            chunkSizeBytes = 256 * 1024,
            maxChunkRetries = 2
        )

        val result = module.uploadFile(
            DownloadTask(
                id = 77L,
                url = "https://example.com/backup.zip",
                filename = "backup.zip",
                mimeType = "application/zip",
                destination = localFile.absolutePath,
                totalBytes = payload.size.toLong()
            )
        )

        assertTrue(result is DriveExportStatus.Uploaded)
        assertEquals("drive-file-42", (result as DriveExportStatus.Uploaded).remoteFileId)
        assertTrue(chunk2FaultInjected.get() >= 1)
        assertArrayEquals(payload, uploadedStream.toByteArray())
    }

    @Test
    fun `recoverStaleTasks transitions interrupted active tasks after process death`() = runTest {
        val id1 = repository.insert(
            DownloadTask(
                url = "https://example.com/one.bin",
                filename = "one.bin",
                mimeType = "application/octet-stream",
                category = DownloadCategory.OTHER,
                destination = "/tmp/one.bin",
                status = DownloadStatus.DOWNLOADING
            )
        )
        val id2 = repository.insert(
            DownloadTask(
                url = "https://example.com/two.bin",
                filename = "two.bin",
                mimeType = "application/octet-stream",
                category = DownloadCategory.OTHER,
                destination = "/tmp/two.bin",
                status = DownloadStatus.CONNECTING
            )
        )

        // Ensure autoResume = false so tasks deterministically rest in PAUSED / WAITING_WIFI without starting network calls
        settingsDataStore.update { it.copy(autoResume = false, wifiOnly = true) }

        val manager = DownloadQueueManager(
            context = context,
            repository = repository,
            settingsDataStore = settingsDataStore,
            storageManager = storageManager,
            networkMonitor = networkMonitor,
            notificationHelper = notificationHelper
        )

        val recoveredCount = manager.recoverStaleTasks()
        assertEquals(2, recoveredCount)
        assertTrue(
            repository.getTask(id1)?.status in setOf(DownloadStatus.PAUSED, DownloadStatus.WAITING_WIFI)
        )
        assertTrue(
            repository.getTask(id2)?.status in setOf(DownloadStatus.PAUSED, DownloadStatus.WAITING_WIFI)
        )
    }

    @Test
    fun `wifiOnly network gating reacts to cellular vs wifi capabilities`() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val caps = ShadowNetworkCapabilities.newInstance().apply {
                shadowOf(this).addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                shadowOf(this).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
            shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)

            assertFalse(networkMonitor.canDownload(wifiOnly = true))
            assertTrue(networkMonitor.canDownload(wifiOnly = false))

            val wifiCaps = ShadowNetworkCapabilities.newInstance().apply {
                shadowOf(this).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                shadowOf(this).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                shadowOf(this).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }
            shadowOf(cm).setNetworkCapabilities(activeNetwork, wifiCaps)

            assertTrue(networkMonitor.canDownload(wifiOnly = true))
        }
    }

    @Test
    fun `storage manager exportToSafUri fails gracefully on missing source or denied uri`() = runTest {
        val missingFile = File(tempFolder.root, "does_not_exist.pdf")
        assertFalse(storageManager.exportToSafUri(missingFile, Uri.parse("content://example.denied/file")))

        val realFile = File(tempFolder.newFolder("saf"), "ok.pdf").apply { writeText("pdf") }
        assertFalse(storageManager.exportToSafUri(realFile, Uri.parse("content://example.denied/file")))
    }
}
