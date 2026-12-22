package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppSettings
import com.example.domain.model.SearchEngine
import com.example.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "downloadx_settings")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CRIMSON_ACCENT = booleanPreferencesKey("crimson_accent")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent")
        val CONNECTIONS_PER_FILE = intPreferencesKey("connections_per_file")
        val MAX_RETRY_COUNT = intPreferencesKey("max_retry_count")
        val RETRY_DELAY_SECONDS = intPreferencesKey("retry_delay_seconds")
        val BUFFER_SIZE_KB = intPreferencesKey("buffer_size_kb")
        val BANDWIDTH_LIMIT_KBPS = intPreferencesKey("bandwidth_limit_kbps")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val AUTO_CATEGORIZE = booleanPreferencesKey("auto_categorize")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val CUSTOM_TREE_URI = stringPreferencesKey("custom_tree_uri")
        val BROWSER_HOMEPAGE = stringPreferencesKey("browser_homepage")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            language = prefs[Keys.LANGUAGE]?.let { code ->
                AppLanguage.entries.firstOrNull { it.code == code }
            } ?: AppLanguage.ENGLISH,
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                runCatching { ThemeMode.valueOf(name) }.getOrNull()
            } ?: ThemeMode.AMOLED_DARK,
            crimsonAccent = prefs[Keys.CRIMSON_ACCENT] ?: false,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 3).coerceIn(1, 8),
            connectionsPerFile = (prefs[Keys.CONNECTIONS_PER_FILE] ?: 4).coerceIn(1, 8),
            maxRetryCount = (prefs[Keys.MAX_RETRY_COUNT] ?: 3).coerceIn(0, 10),
            retryDelaySeconds = (prefs[Keys.RETRY_DELAY_SECONDS] ?: 5).coerceIn(1, 60),
            bufferSizeKb = (prefs[Keys.BUFFER_SIZE_KB] ?: 64).coerceIn(8, 512),
            bandwidthLimitKbps = (prefs[Keys.BANDWIDTH_LIMIT_KBPS] ?: 0).coerceAtLeast(0),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            autoResume = prefs[Keys.AUTO_RESUME] ?: true,
            autoCategorize = prefs[Keys.AUTO_CATEGORIZE] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            customTreeUri = prefs[Keys.CUSTOM_TREE_URI],
            browserHomepage = prefs[Keys.BROWSER_HOMEPAGE] ?: "https://duckduckgo.com",
            searchEngine = prefs[Keys.SEARCH_ENGINE]?.let { name ->
                runCatching { SearchEngine.valueOf(name) }.getOrNull()
            } ?: SearchEngine.DUCKDUCKGO,
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = AppSettings(
                language = prefs[Keys.LANGUAGE]?.let { code ->
                    AppLanguage.entries.firstOrNull { it.code == code }
                } ?: AppLanguage.ENGLISH,
                themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                    runCatching { ThemeMode.valueOf(name) }.getOrNull()
                } ?: ThemeMode.AMOLED_DARK,
                crimsonAccent = prefs[Keys.CRIMSON_ACCENT] ?: false,
                maxConcurrentDownloads = prefs[Keys.MAX_CONCURRENT] ?: 3,
                connectionsPerFile = prefs[Keys.CONNECTIONS_PER_FILE] ?: 4,
                maxRetryCount = prefs[Keys.MAX_RETRY_COUNT] ?: 3,
                retryDelaySeconds = prefs[Keys.RETRY_DELAY_SECONDS] ?: 5,
                bufferSizeKb = prefs[Keys.BUFFER_SIZE_KB] ?: 64,
                bandwidthLimitKbps = prefs[Keys.BANDWIDTH_LIMIT_KBPS] ?: 0,
                wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
                autoResume = prefs[Keys.AUTO_RESUME] ?: true,
                autoCategorize = prefs[Keys.AUTO_CATEGORIZE] ?: true,
                notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
                customTreeUri = prefs[Keys.CUSTOM_TREE_URI],
                browserHomepage = prefs[Keys.BROWSER_HOMEPAGE] ?: "https://duckduckgo.com",
                searchEngine = prefs[Keys.SEARCH_ENGINE]?.let { name ->
                    runCatching { SearchEngine.valueOf(name) }.getOrNull()
                } ?: SearchEngine.DUCKDUCKGO,
            )
            val updated = transform(current)
            prefs[Keys.LANGUAGE] = updated.language.code
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.CRIMSON_ACCENT] = updated.crimsonAccent
            prefs[Keys.MAX_CONCURRENT] = updated.maxConcurrentDownloads.coerceIn(1, 8)
            prefs[Keys.CONNECTIONS_PER_FILE] = updated.connectionsPerFile.coerceIn(1, 8)
            prefs[Keys.MAX_RETRY_COUNT] = updated.maxRetryCount.coerceIn(0, 10)
            prefs[Keys.RETRY_DELAY_SECONDS] = updated.retryDelaySeconds.coerceIn(1, 60)
            prefs[Keys.BUFFER_SIZE_KB] = updated.bufferSizeKb.coerceIn(8, 512)
            prefs[Keys.BANDWIDTH_LIMIT_KBPS] = updated.bandwidthLimitKbps.coerceAtLeast(0)
            prefs[Keys.WIFI_ONLY] = updated.wifiOnly
            prefs[Keys.AUTO_RESUME] = updated.autoResume
            prefs[Keys.AUTO_CATEGORIZE] = updated.autoCategorize
            prefs[Keys.NOTIFICATIONS_ENABLED] = updated.notificationsEnabled
            if (updated.customTreeUri != null) {
                prefs[Keys.CUSTOM_TREE_URI] = updated.customTreeUri
            } else {
                prefs.remove(Keys.CUSTOM_TREE_URI)
            }
            prefs[Keys.BROWSER_HOMEPAGE] = updated.browserHomepage
            prefs[Keys.SEARCH_ENGINE] = updated.searchEngine.name
        }
    }
}
