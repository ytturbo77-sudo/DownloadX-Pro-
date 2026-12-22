package com.example.core.di

import android.content.Context
import com.example.data.preferences.SettingsDataStore
import com.example.data.repository.BookmarkRepository
import com.example.data.repository.DownloadRepository
import com.example.database.DownloadXDatabase
import com.example.download.DownloadQueueManager
import com.example.drive.DriveExportModule
import com.example.drive.GoogleDriveResumableExportModule
import com.example.network.HttpClientProvider
import com.example.network.NetworkMonitor
import com.example.notifications.DownloadNotificationHelper
import com.example.storage.StorageManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: DownloadXDatabase by lazy { DownloadXDatabase.getInstance(appContext) }
    val settingsDataStore: SettingsDataStore by lazy { SettingsDataStore(appContext) }
    val downloadRepository: DownloadRepository by lazy { DownloadRepository(database.downloadDao()) }
    val bookmarkRepository: BookmarkRepository by lazy { BookmarkRepository(database.bookmarkDao()) }
    val storageManager: StorageManager by lazy { StorageManager(appContext) }
    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(appContext) }
    val notificationHelper: DownloadNotificationHelper by lazy { DownloadNotificationHelper(appContext) }

    // Real Google Drive v3 resumable uploader; returns NotConfigured until official OAuth token provider is wired
    val driveExportModule: DriveExportModule by lazy {
        GoogleDriveResumableExportModule(
            client = HttpClientProvider.createClient(connectTimeoutSeconds = 20, readTimeoutSeconds = 60),
            accessTokenProvider = { null },
            accountEmailProvider = { null }
        )
    }

    val downloadQueueManager: DownloadQueueManager by lazy {
        DownloadQueueManager(
            context = appContext,
            repository = downloadRepository,
            settingsDataStore = settingsDataStore,
            storageManager = storageManager,
            networkMonitor = networkMonitor,
            notificationHelper = notificationHelper,
        )
    }
}
