package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.core.security.FilenameSanitizer
import com.example.core.security.UrlValidator
import com.example.domain.model.AppSettings
import com.example.domain.model.BrowserBookmark
import com.example.domain.model.BrowserTab
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    settings: AppSettings,
    bookmarks: List<BrowserBookmark>,
    onDownloadUrl: (String) -> Unit,
    onAddBookmark: (title: String, url: String) -> Unit,
    onRemoveBookmark: (Long) -> Unit,
    onOpenExternal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val initialHome = settings.browserHomepage.ifBlank { settings.searchEngine.homepage }
    val tabs = remember {
        mutableStateListOf(BrowserTab(id = UUID.randomUUID().toString(), url = initialHome, title = "Home"))
    }
    var activeTabIndex by remember { mutableIntStateOf(0) }
    val activeTab = tabs.getOrNull(activeTabIndex) ?: tabs.first()

    var addressInput by remember(activeTab.id, activeTab.url) { mutableStateOf(activeTab.url) }
    var detectedDownloadUrl by remember { mutableStateOf<String?>(null) }
    var detectedDownloadLabel by remember { mutableStateOf<String?>(null) }
    var contextMenuUrl by remember { mutableStateOf<String?>(null) }
    var sslWarningShown by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun navigateInput(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val target = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> settings.searchEngine.searchUrlPrefix + URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        }
        sslWarningShown = false
        detectedDownloadUrl = null
        detectedDownloadLabel = null
        addressInput = target
        webViewRef?.loadUrl(target)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("browser_screen")
    ) {
        // Address Bar & Title/Domain
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val host = runCatching { URI(activeTab.url).host.orEmpty() }.getOrDefault("")
                    val isHttps = activeTab.url.startsWith("https://")
                    Icon(
                        imageVector = if (isHttps) Icons.Outlined.Lock else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = if (isHttps) StatusSuccess else StatusError,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${activeTab.title} · ${host.ifBlank { settings.searchEngine.label }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedTextField(
                        value = addressInput,
                        onValueChange = { addressInput = it },
                        placeholder = { Text(stringResource(R.string.browser_url_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { navigateInput(addressInput) }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_url_input")
                    )
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
                    }
                    IconButton(onClick = { onAddBookmark(activeTab.title, activeTab.url) }) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = stringResource(R.string.browser_add_bookmark))
                    }
                }

                if (activeTab.isLoading) {
                    LinearProgressIndicator(
                        progress = { (activeTab.progress / 100f).coerceIn(0.05f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }

                // Toolbar row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { webViewRef?.goBack() },
                        enabled = activeTab.canGoBack
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                    IconButton(
                        onClick = { webViewRef?.goForward() },
                        enabled = activeTab.canGoForward
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = stringResource(R.string.action_forward))
                    }
                    IconButton(onClick = { navigateInput(initialHome) }) {
                        Icon(Icons.Outlined.Home, contentDescription = stringResource(R.string.browser_home))
                    }
                    IconButton(onClick = { showBookmarksSheet = true }) {
                        Icon(Icons.Outlined.Bookmarks, contentDescription = stringResource(R.string.browser_bookmarks))
                    }
                    IconButton(onClick = { showTabsSheet = true }) {
                        Icon(Icons.Outlined.Tab, contentDescription = stringResource(R.string.browser_tabs))
                    }
                    IconButton(onClick = { onOpenExternal(activeTab.url) }) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = stringResource(R.string.browser_open_external))
                    }
                }
            }
        }

        // TLS error warning
        AnimatedVisibility(visible = sslWarningShown) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StatusError.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusError)
                Text(
                    text = stringResource(R.string.browser_tls_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusError,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Detected downloadable link banner
        AnimatedVisibility(visible = detectedDownloadUrl != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detectedDownloadLabel ?: stringResource(R.string.browser_download_detected),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = detectedDownloadUrl.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        detectedDownloadUrl = null
                        detectedDownloadLabel = null
                    },
                    modifier = Modifier.testTag("browser_download_dismiss_btn")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_close))
                }
                Button(
                    onClick = {
                        detectedDownloadUrl?.let { onDownloadUrl(it) }
                        detectedDownloadUrl = null
                        detectedDownloadLabel = null
                    },
                    modifier = Modifier.testTag("browser_download_banner_btn")
                ) {
                    Text(stringResource(R.string.action_download))
                }
            }
        }

        // Secure WebView (NO JavaScript interface, strict TLS validation, no file access)
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    this.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        setSupportMultipleWindows(false)
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        safeBrowsingEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        builtInZoomControls = true
                        displayZoomControls = false
                    }
                    setDownloadListener { url, _, contentDisposition, mimetype, _ ->
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            detectedDownloadUrl = url
                            val resolved = FilenameSanitizer.resolveFilename(url, contentDisposition, mimetype)
                            val isAttachment = contentDisposition?.contains("attachment", ignoreCase = true) == true
                            detectedDownloadLabel = if (isAttachment) "Attachment: $resolved" else resolved
                        }
                    }
                    setOnLongClickListener {
                        val hit = hitTestResult
                        val extra = hit.extra
                        if (!extra.isNullOrBlank() && (extra.startsWith("http://") || extra.startsWith("https://"))) {
                            if (hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                                hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                            ) {
                                contextMenuUrl = extra
                                return@setOnLongClickListener true
                            }
                        }
                        false
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUrl = request?.url?.toString() ?: return false
                            if (!reqUrl.startsWith("http://") && !reqUrl.startsWith("https://")) {
                                return true // Block non-HTTP schemes like file://, javascript:, intent://
                            }
                            if (UrlValidator.isDirectDownloadCandidate(reqUrl)) {
                                detectedDownloadUrl = reqUrl
                                detectedDownloadLabel = FilenameSanitizer.resolveFilename(reqUrl, null, null)
                                return true
                            }
                            return false
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            sslWarningShown = false
                            val safeUrl = url ?: activeTab.url
                            addressInput = safeUrl
                            tabs[activeTabIndex] = tabs[activeTabIndex].copy(
                                url = safeUrl,
                                isLoading = true,
                                canGoBack = view?.canGoBack() ?: false,
                                canGoForward = view?.canGoForward() ?: false
                            )
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            val safeUrl = url ?: activeTab.url
                            tabs[activeTabIndex] = tabs[activeTabIndex].copy(
                                url = safeUrl,
                                title = view?.title?.ifBlank { safeUrl } ?: safeUrl,
                                isLoading = false,
                                progress = 100,
                                canGoBack = view?.canGoBack() ?: false,
                                canGoForward = view?.canGoForward() ?: false
                            )
                        }

                        override fun onReceivedSslError(
                            view: WebView?,
                            handler: SslErrorHandler?,
                            error: SslError?
                        ) {
                            // Never bypass TLS certificate errors
                            handler?.cancel()
                            sslWarningShown = true
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            if (activeTabIndex in tabs.indices) {
                                tabs[activeTabIndex] = tabs[activeTabIndex].copy(
                                    progress = newProgress,
                                    isLoading = newProgress in 1..99
                                )
                            }
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            if (activeTabIndex in tabs.indices && !title.isNullOrBlank()) {
                                tabs[activeTabIndex] = tabs[activeTabIndex].copy(title = title)
                            }
                        }
                    }
                    loadUrl(activeTab.url)
                    webViewRef = this
                }
            }
        )
    }

    // Long-press link/image context dialog
    contextMenuUrl?.let { targetUrl ->
        AlertDialog(
            onDismissRequest = { contextMenuUrl = null },
            title = { Text(stringResource(R.string.browser_download_link)) },
            text = {
                Text(
                    text = targetUrl,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDownloadUrl(targetUrl)
                    contextMenuUrl = null
                }) {
                    Text(stringResource(R.string.action_download))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    onOpenExternal(targetUrl)
                    contextMenuUrl = null
                }) {
                    Text(stringResource(R.string.browser_open_external))
                }
            }
        )
    }

    if (showBookmarksSheet) {
        ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(stringResource(R.string.browser_bookmarks), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                if (bookmarks.isEmpty()) {
                    Text(
                        stringResource(R.string.browser_no_bookmarks),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        navigateInput(bm.url)
                                        showBookmarksSheet = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bm.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(bm.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onRemoveBookmark(bm.id) }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.action_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTabsSheet) {
        ModalBottomSheet(onDismissRequest = { showTabsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.browser_tabs), style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(onClick = {
                        tabs.add(BrowserTab(id = UUID.randomUUID().toString(), url = initialHome, title = "New Tab"))
                        activeTabIndex = tabs.lastIndex
                        webViewRef?.loadUrl(initialHome)
                        showTabsSheet = false
                    }) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.browser_new_tab))
                    }
                }
                tabs.forEachIndexed { index, tab ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (index == activeTabIndex) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                activeTabIndex = index
                                webViewRef?.loadUrl(tab.url)
                                showTabsSheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tab.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tab.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (tabs.size > 1) {
                                IconButton(onClick = {
                                    tabs.removeAt(index)
                                    activeTabIndex = activeTabIndex.coerceAtMost(tabs.lastIndex)
                                }) {
                                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_close))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
