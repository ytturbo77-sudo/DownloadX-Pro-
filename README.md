# DownloadX Pro

A production-oriented universal Android download manager built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **DataStore**, **WorkManager**, **OkHttp**, **Media3 (ExoPlayer)**, **Coil**, and Android **PdfRenderer**.

## Key Features
- **Universal HTTP/HTTPS Download Engine**: Concurrent task scheduling, HEAD/`Range: bytes=0-0` probing, safe segmented Range downloads using isolated `.seg_N` temp parts, non-destructive resume (`If-Range`/`Range`), `Retry-After` compliance, configurable timeouts/buffers/bandwidth throttling, and Wi-Fi-only monitoring.
- **Integrity & Security**: Magic-byte file signature verification, SHA-256 checksum calculation, Content-Disposition UTF-8 parsing, filename sanitization, duplicate file numbering, strict TLS verification (never bypasses SSL errors), blocked private/localhost browser download targets, zero JavaScript bridges in WebView, and explicit warning confirmation before opening APK files.
- **6 Integrated Screens**:
  1. **Home** — Live telemetry arc gauge, counters, URL input, clipboard paste, batch link import, and recent transfers.
  2. **Downloads** — Global progress bar, bulk queue controls (Pause/Resume/Retry Failed/Cancel All/Clear Completed), search, sort, status & category filters, and detailed task sheet.
  3. **Browser** — Lightweight secure WebView with tabs, bookmarks, search engine picker, TLS indicator, download link detection, and long-press context menu.
  4. **Media** — Local Media3 ExoPlayer video/audio player and Coil image gallery.
  5. **PDF Library** — Automatic PDF detection, `PdfRenderer` cover thumbnails, page counts, folder collections, SAF export, and storage/duplicate report.
  6. **Settings** — English & Arabic (full RTL) language switching, AMOLED Dark / Light / System themes, optional Crimson accent, engine tuning sliders, notification permission flow, SAF directory picker, and Google Drive OAuth status note.

## Architecture
- `core/di` — `AppContainer` constructor-injection dependency graph
- `core/security` — `UrlValidator`, `FilenameSanitizer`, `FileVerifier`
- `core/util` — `FileTypeDetector`, `Formatters`, `LocaleHelper`
- `domain/model` — Immutable domain models and settings
- `database` — Room `DownloadXDatabase`, entities, DAOs, and migrations
- `data/preferences` — `SettingsDataStore`
- `data/repository` — `DownloadRepository`, `BookmarkRepository`
- `network` — `HttpClientProvider`, `NetworkMonitor`, `BandwidthLimiter`
- `download` — `HttpDownloadExecutor`, `DownloadQueueManager`, `DownloadQueueWorker`
- `storage` — `StorageManager` (SAF, `StatFs`, `FileProvider`)
- `pdf` — `PdfMetadataReader` (`PdfRenderer`)
- `notifications` — `DownloadNotificationHelper`, `DownloadActionReceiver`
- `drive` — Optional `DriveExportModule` interface (no hardcoded secrets)
- `ui` — Compose screens, components, navigation, theme, and `MainViewModel`

## Build & Test Commands
```bash
# Build Debug APK
./gradlew :app:assembleDebug

# Run Unit & Integration Tests (JVM + Robolectric + local HTTP server)
./gradlew :app:testDebugUnitTest
```

## Notes & Known Limitations
- **Google Drive Direct Upload**: Requires configuring a real OAuth 2.0 Client ID for Google Drive API; zero credentials are hardcoded. Exporting any completed file to Drive or another app works immediately via Android System Share / SAF.
- **Dependency Injection**: Uses a clean manual `AppContainer` constructor-injection graph rather than Hilt to maintain fast, compatible builds with AGP 9.1.1 / Kotlin 2.4.21.
- **APK Policy Compliance**: No `REQUEST_INSTALL_PACKAGES` or broad storage permissions are requested. Opening an APK always requires explicit user confirmation.
