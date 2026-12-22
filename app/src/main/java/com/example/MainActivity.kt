package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.util.LocaleHelper
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadTask
import com.example.ui.MainViewModel
import com.example.ui.components.ApkSecurityWarningDialog
import com.example.ui.components.DeleteDownloadDialog
import com.example.ui.components.TaskDetailsBottomSheet
import com.example.ui.navigation.MainDestination
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MediaScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.DownloadXTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val baseContext = LocalContext.current
            val localizedContext = remember(settings.language) {
                LocaleHelper.createLocalizedContext(baseContext, settings.language)
            }
            val layoutDirection = if (settings.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalLayoutDirection provides layoutDirection
            ) {
                DownloadXTheme(
                    themeMode = settings.themeMode,
                    crimsonAccent = settings.crimsonAccent,
                    isArabic = settings.language.isRtl
                ) {
                    DownloadXRoot(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val extracted = com.example.core.security.UrlValidator.extractUrls(shared)
            extracted.forEach { url ->
                viewModel.enqueueUrl(url)
            }
        }
    }
}

@Composable
private fun DownloadXRoot(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: MainDestination.HOME.route

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allTasks by viewModel.allTasks.collectAsStateWithLifecycle()
    val filteredTasks by viewModel.filteredTasks.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val throughputHistory by viewModel.throughputHistory.collectAsStateWithLifecycle()
    val activeConnections by viewModel.activeConnections.collectAsStateWithLifecycle()
    val activeDomains by viewModel.activeDomains.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var pendingApkTask by remember { mutableStateOf<DownloadTask?>(null) }
    var pendingDeleteTask by remember { mutableStateOf<DownloadTask?>(null) }
    var detailsTask by remember { mutableStateOf<DownloadTask?>(null) }
    var exportTargetTask by remember { mutableStateOf<DownloadTask?>(null) }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val task = exportTargetTask
        exportTargetTask = null
        if (uri != null && task != null) {
            viewModel.exportFileToUri(task, uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun requestOpenTask(task: DownloadTask) {
        if (task.category == DownloadCategory.APPLICATIONS || task.filename.endsWith(".apk", ignoreCase = true)) {
            pendingApkTask = task
        } else {
            viewModel.openFile(task)
        }
    }

    fun navigateTo(destination: MainDestination) {
        navController.navigate(destination.route) {
            popUpTo(MainDestination.HOME.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        MainDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                alwaysShowLabel = false,
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        MainDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = MainDestination.HOME.route
                    ) {
                        composable(MainDestination.HOME.route) {
                            HomeScreen(
                                metrics = metrics,
                                recentTasks = allTasks,
                                throughputHistory = throughputHistory,
                                activeConnections = activeConnections,
                                activeDomains = activeDomains,
                                isOnline = isOnline,
                                onEnqueueUrl = { viewModel.enqueueUrl(it) },
                                onEnqueueBatch = { viewModel.enqueueBatch(it) },
                                onOpenFilesTab = { navigateTo(MainDestination.LIBRARY) },
                                onSeeAllDownloads = { navigateTo(MainDestination.DOWNLOADS) },
                                onPause = viewModel::pause,
                                onResume = viewModel::resume,
                                onCancel = viewModel::cancel,
                                onOpenTask = ::requestOpenTask,
                                onShareTask = viewModel::shareFile,
                                onDeleteTask = { pendingDeleteTask = it },
                                onDetailsTask = { detailsTask = it },
                                onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                            )
                        }
                        composable(MainDestination.DOWNLOADS.route) {
                            DownloadsScreen(
                                tasks = filteredTasks,
                                metrics = metrics,
                                filterState = filterState,
                                onUpdateFilter = viewModel::updateFilter,
                                onPauseAll = viewModel::pauseAll,
                                onResumeAll = viewModel::resumeAll,
                                onRetryFailed = viewModel::retryFailed,
                                onCancelAll = viewModel::cancelAll,
                                onClearCompleted = viewModel::clearCompleted,
                                onPause = viewModel::pause,
                                onResume = viewModel::resume,
                                onCancel = viewModel::cancel,
                                onOpenTask = ::requestOpenTask,
                                onShareTask = viewModel::shareFile,
                                onDeleteTask = { pendingDeleteTask = it },
                                onDetailsTask = { detailsTask = it }
                            )
                        }
                        composable(MainDestination.BROWSER.route) {
                            BrowserScreen(
                                settings = settings,
                                bookmarks = bookmarks,
                                onDownloadUrl = { viewModel.enqueueUrl(it, fromBrowser = true) },
                                onAddBookmark = viewModel::addBookmark,
                                onRemoveBookmark = viewModel::removeBookmark,
                                onOpenExternal = viewModel::openExternalBrowser
                            )
                        }
                        composable(MainDestination.MEDIA.route) {
                            MediaScreen(
                                allTasks = allTasks,
                                onShare = viewModel::shareFile,
                                onDelete = { pendingDeleteTask = it },
                                onOpen = ::requestOpenTask
                            )
                        }
                        composable(MainDestination.LIBRARY.route) {
                            LibraryScreen(
                                allTasks = allTasks,
                                storageStats = metrics.storageStats,
                                onOpenTask = ::requestOpenTask,
                                onShareTask = viewModel::shareFile,
                                onExportTask = { task ->
                                    exportTargetTask = task
                                    exportDocumentLauncher.launch(task.filename)
                                },
                                onDeleteTask = { pendingDeleteTask = it },
                                onDeleteBatch = { tasks, delFile -> viewModel.deleteTasks(tasks, delFile) },
                                onUpdateFolder = viewModel::updateTaskFolder,
                                onMoveBatchToFolder = viewModel::moveTasksToFolder
                            )
                        }
                        composable(MainDestination.SETTINGS.route) {
                            val driveStatus by viewModel.driveExportModule.statusFlow.collectAsStateWithLifecycle()
                            SettingsScreen(
                                settings = settings,
                                hasNotificationPermission = viewModel.notificationHelper.hasNotificationPermission(),
                                driveStatus = driveStatus,
                                onUpdateSettings = viewModel::updateSettings
                            )
                        }
                    }
                }
            }
        }
    }

    pendingApkTask?.let { apk ->
        ApkSecurityWarningDialog(
            filename = apk.filename,
            onConfirmOpen = {
                pendingApkTask = null
                viewModel.openFile(apk)
            },
            onDismiss = { pendingApkTask = null }
        )
    }

    pendingDeleteTask?.let { task ->
        DeleteDownloadDialog(
            task = task,
            onConfirmDelete = { deleteFile ->
                pendingDeleteTask = null
                viewModel.deleteTask(task, deleteFile)
            },
            onDismiss = { pendingDeleteTask = null }
        )
    }

    detailsTask?.let { task ->
        val freshTask = allTasks.firstOrNull { it.id == task.id } ?: task
        TaskDetailsBottomSheet(
            task = freshTask,
            onDismiss = { detailsTask = null },
            onVerify = { viewModel.verifyTask(freshTask.id) },
            onRestart = {
                viewModel.restart(freshTask.id)
                detailsTask = null
            },
            onMovePriority = { up -> viewModel.adjustQueuePriority(freshTask, up) },
            onOpen = { requestOpenTask(freshTask) },
            onShare = { viewModel.shareFile(freshTask) },
            onExport = {
                exportTargetTask = freshTask
                exportDocumentLauncher.launch(freshTask.filename)
            }
        )
    }
}
