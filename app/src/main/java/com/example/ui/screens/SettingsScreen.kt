package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppSettings
import com.example.domain.model.SearchEngine
import com.example.domain.model.ThemeMode
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TelemetryLabelStyle
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    hasNotificationPermission: Boolean,
    driveStatus: com.example.drive.DriveExportStatus = com.example.drive.DriveExportStatus.NotConfigured,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var homepageInput by remember(settings.browserHomepage) { mutableStateOf(settings.browserHomepage) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onUpdateSettings { it.copy(customTreeUri = uri.toString()) }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onUpdateSettings { it.copy(notificationsEnabled = granted) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Appearance & Language
        item {
            SettingsCard(
                title = stringResource(R.string.settings_appearance),
                icon = Icons.Outlined.Palette
            ) {
                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.language == AppLanguage.ENGLISH,
                        onClick = { onUpdateSettings { it.copy(language = AppLanguage.ENGLISH) } },
                        label = { Text("English") },
                        modifier = Modifier.testTag("lang_en_chip")
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.ARABIC,
                        onClick = { onUpdateSettings { it.copy(language = AppLanguage.ARABIC) } },
                        label = { Text("العربية (RTL)") },
                        modifier = Modifier.testTag("lang_ar_chip")
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.themeMode == ThemeMode.AMOLED_DARK,
                        onClick = { onUpdateSettings { it.copy(themeMode = ThemeMode.AMOLED_DARK) } },
                        label = { Text(stringResource(R.string.settings_theme_amoled)) },
                        modifier = Modifier.testTag("theme_amoled_chip")
                    )
                    FilterChip(
                        selected = settings.themeMode == ThemeMode.LIGHT,
                        onClick = { onUpdateSettings { it.copy(themeMode = ThemeMode.LIGHT) } },
                        label = { Text(stringResource(R.string.settings_theme_light)) },
                        modifier = Modifier.testTag("theme_light_chip")
                    )
                    FilterChip(
                        selected = settings.themeMode == ThemeMode.SYSTEM,
                        onClick = { onUpdateSettings { it.copy(themeMode = ThemeMode.SYSTEM) } },
                        label = { Text(stringResource(R.string.settings_theme_system)) }
                    )
                }

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_accent_crimson),
                    subtitle = stringResource(R.string.settings_accent_crimson_desc),
                    checked = settings.crimsonAccent,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(crimsonAccent = checked) } },
                    testTag = "crimson_accent_switch"
                )
            }
        }

        // Download Engine
        item {
            SettingsCard(
                title = stringResource(R.string.settings_engine),
                icon = Icons.Outlined.Speed
            ) {
                SettingsSliderRow(
                    title = stringResource(R.string.settings_max_concurrent),
                    valueLabel = "${settings.maxConcurrentDownloads}",
                    value = settings.maxConcurrentDownloads.toFloat(),
                    range = 1f..8f,
                    steps = 6,
                    onValueChange = { v -> onUpdateSettings { it.copy(maxConcurrentDownloads = v.roundToInt()) } }
                )
                SettingsSliderRow(
                    title = stringResource(R.string.settings_connections_per_file),
                    valueLabel = "${settings.connectionsPerFile}x",
                    value = settings.connectionsPerFile.toFloat(),
                    range = 1f..8f,
                    steps = 6,
                    onValueChange = { v -> onUpdateSettings { it.copy(connectionsPerFile = v.roundToInt()) } }
                )
                SettingsSliderRow(
                    title = stringResource(R.string.settings_retry_count),
                    valueLabel = "${settings.maxRetryCount}",
                    value = settings.maxRetryCount.toFloat(),
                    range = 0f..10f,
                    steps = 9,
                    onValueChange = { v -> onUpdateSettings { it.copy(maxRetryCount = v.roundToInt()) } }
                )
                SettingsSliderRow(
                    title = stringResource(R.string.settings_retry_delay),
                    valueLabel = "${settings.retryDelaySeconds}s",
                    value = settings.retryDelaySeconds.toFloat(),
                    range = 1f..30f,
                    steps = 28,
                    onValueChange = { v -> onUpdateSettings { it.copy(retryDelaySeconds = v.roundToInt()) } }
                )
                SettingsSliderRow(
                    title = stringResource(R.string.settings_buffer_size),
                    valueLabel = "${settings.bufferSizeKb} KB",
                    value = settings.bufferSizeKb.toFloat(),
                    range = 16f..256f,
                    steps = 14,
                    onValueChange = { v -> onUpdateSettings { it.copy(bufferSizeKb = (v / 16f).roundToInt() * 16) } }
                )
                SettingsSliderRow(
                    title = stringResource(R.string.settings_bandwidth_limit),
                    valueLabel = if (settings.bandwidthLimitKbps == 0) "∞" else "${settings.bandwidthLimitKbps} KB/s",
                    value = settings.bandwidthLimitKbps.toFloat(),
                    range = 0f..10000f,
                    steps = 19,
                    onValueChange = { v -> onUpdateSettings { it.copy(bandwidthLimitKbps = (v / 500f).roundToInt() * 500) } }
                )

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_wifi_only),
                    checked = settings.wifiOnly,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(wifiOnly = checked) } }
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_resume),
                    checked = settings.autoResume,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(autoResume = checked) } }
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_categorize),
                    checked = settings.autoCategorize,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(autoCategorize = checked) } }
                )
            }
        }

        // Notifications
        item {
            SettingsCard(
                title = stringResource(R.string.settings_notifications),
                icon = Icons.Outlined.Notifications
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_notifications),
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(notificationsEnabled = checked) } }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                    OutlinedButton(
                        onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.settings_notification_grant))
                    }
                }
            }
        }

        // Storage
        item {
            SettingsCard(
                title = stringResource(R.string.settings_storage),
                icon = Icons.Outlined.Folder
            ) {
                Text(
                    text = settings.customTreeUri ?: stringResource(R.string.settings_default_dir),
                    style = TelemetryLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { folderPickerLauncher.launch(null) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.settings_download_dir))
                    }
                    if (settings.customTreeUri != null) {
                        OutlinedButton(
                            onClick = { onUpdateSettings { it.copy(customTreeUri = null) } }
                        ) {
                            Text("Reset")
                        }
                    }
                }
            }
        }

        // Browser
        item {
            SettingsCard(
                title = stringResource(R.string.settings_browser),
                icon = Icons.Outlined.Public
            ) {
                Text(stringResource(R.string.settings_search_engine), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchEngine.entries.forEach { engine ->
                        FilterChip(
                            selected = settings.searchEngine == engine,
                            onClick = { onUpdateSettings { it.copy(searchEngine = engine) } },
                            label = { Text(engine.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = homepageInput,
                    onValueChange = { homepageInput = it },
                    label = { Text(stringResource(R.string.settings_homepage)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onUpdateSettings { it.copy(browserHomepage = homepageInput.trim()) } },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }

        // Battery Optimization Compatibility
        item {
            val powerManager = remember(context) {
                context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
            }
            val ignoringBattery = remember(powerManager) {
                powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
            }
            SettingsCard(
                title = "Background Reliability",
                icon = Icons.Outlined.Notifications
            ) {
                Text(
                    text = if (ignoringBattery) "Battery Optimization: Unrestricted"
                    else "Battery Optimization: Active (may throttle background transfers)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ignoringBattery) com.example.ui.theme.StatusSuccess else StatusWarning
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Battery Optimization Settings")
                }
            }
        }

        // Google Drive Resumable Upload Module
        item {
            SettingsCard(
                title = stringResource(R.string.settings_cloud),
                icon = Icons.Outlined.CloudUpload
            ) {
                val (statusText, statusColor) = when (driveStatus) {
                    is com.example.drive.DriveExportStatus.NotConfigured ->
                        stringResource(R.string.settings_drive_status) to StatusWarning
                    is com.example.drive.DriveExportStatus.Ready ->
                        "Connected: ${driveStatus.accountEmail}" to com.example.ui.theme.StatusSuccess
                    is com.example.drive.DriveExportStatus.Uploading ->
                        "Uploading ${(driveStatus.progress * 100).toInt()}%…" to MaterialTheme.colorScheme.primary
                    is com.example.drive.DriveExportStatus.Uploaded ->
                        "Uploaded (ID: ${driveStatus.remoteFileId})" to com.example.ui.theme.StatusSuccess
                    is com.example.drive.DriveExportStatus.Error ->
                        "Upload error: ${driveStatus.message}" to com.example.ui.theme.StatusError
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge,
                    color = statusColor
                )
                Text(
                    text = stringResource(R.string.settings_drive_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Security note
        item {
            SettingsCard(
                title = "Security",
                icon = Icons.Outlined.Security
            ) {
                Text(
                    text = stringResource(R.string.settings_security_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
private fun SettingsSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(valueLabel, style = TelemetryLabelStyle, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}
