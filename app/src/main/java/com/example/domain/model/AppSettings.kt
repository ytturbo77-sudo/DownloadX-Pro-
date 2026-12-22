package com.example.domain.model

enum class ThemeMode {
    AMOLED_DARK,
    LIGHT,
    SYSTEM
}

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    ENGLISH("en", false),
    ARABIC("ar", true)
}

enum class SearchEngine(val label: String, val searchUrlPrefix: String, val homepage: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=", "https://duckduckgo.com"),
    GOOGLE("Google", "https://www.google.com/search?q=", "https://www.google.com"),
    BING("Bing", "https://www.bing.com/search?q=", "https://www.bing.com")
}

data class AppSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: ThemeMode = ThemeMode.AMOLED_DARK,
    val crimsonAccent: Boolean = false,
    val maxConcurrentDownloads: Int = 3,
    val connectionsPerFile: Int = 4,
    val maxRetryCount: Int = 3,
    val retryDelaySeconds: Int = 5,
    val bufferSizeKb: Int = 64,
    val bandwidthLimitKbps: Int = 0, // 0 = unlimited
    val wifiOnly: Boolean = false,
    val autoResume: Boolean = true,
    val autoCategorize: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val customTreeUri: String? = null,
    val browserHomepage: String = "https://duckduckgo.com",
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val connectTimeoutSeconds: Int = 20,
    val readTimeoutSeconds: Int = 45,
)
