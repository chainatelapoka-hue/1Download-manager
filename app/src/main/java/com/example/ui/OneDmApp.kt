package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DownloadStatus
import com.example.model.LockType
import com.example.model.PostScheduleAction
import com.example.ui.components.NewDownloadDialog
import com.example.ui.components.SecurityLockOverlay
import com.example.ui.screens.BrowserTabScreen
import com.example.ui.screens.DownloadsDashboardScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.SettingsScreen
import kotlinx.coroutines.launch

@Composable
fun OneDmApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val addressInput by viewModel.addressInput.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val sniffedMediaByTab by viewModel.sniffedMediaByTab.collectAsStateWithLifecycle()
    val blockedAdsCount by viewModel.blockedAdsCount.collectAsStateWithLifecycle()
    val matchedApp by viewModel.matchedApp.collectAsStateWithLifecycle()
    val newDownloadDraft by viewModel.newDownloadDraft.collectAsStateWithLifecycle()
    val isAppUnlocked by viewModel.isAppUnlocked.collectAsStateWithLifecycle()
    val isPrivateVaultUnlocked by viewModel.isPrivateVaultUnlocked.collectAsStateWithLifecycle()
    val allDownloads by viewModel.allDownloads.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val adblockRules by viewModel.adblockRules.collectAsStateWithLifecycle()
    val speedHistory by viewModel.speedHistory.collectAsStateWithLifecycle()
    val totalSpeedBytesPerSec by viewModel.totalSpeedBytesPerSec.collectAsStateWithLifecycle()

    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val activeSniffedMedia = sniffedMediaByTab[activeTab.id].orEmpty()
    val activeDownloadCount = allDownloads.count { it.status == DownloadStatus.ACTIVE.id }

    var lastPromptedClipboard by remember { mutableStateOf("") }
    var notificationPrompted by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationPrompted) {
            notificationPrompted = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.postScheduleEvents.collect { action ->
            when (action) {
                PostScheduleAction.NONE -> Unit
                PostScheduleAction.WIFI_SETTINGS -> {
                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_WIFI)
                    } else {
                        Intent(Settings.ACTION_WIFI_SETTINGS)
                    }
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                }
                PostScheduleAction.CLOSE_APP -> {
                    (context as? Activity)?.finishAndRemoveTask()
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, settings.clipboardMonitorEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && settings.clipboardMonitorEnabled) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clipText = clipboard?.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(context)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                val looksLikeDownloadLink = clipText.startsWith("http://", ignoreCase = true) ||
                    clipText.startsWith("https://", ignoreCase = true) ||
                    clipText.startsWith("magnet:?", ignoreCase = true)

                if (looksLikeDownloadLink && clipText != lastPromptedClipboard) {
                    lastPromptedClipboard = clipText
                    coroutineScope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = "Link detected in clipboard",
                            actionLabel = "Download",
                            duration = SnackbarDuration.Short
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.prepareDownloadDialog(clipText)
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val appLocked = settings.appLockEnabled &&
        !settings.lockPrivateFolderOnly &&
        !isAppUnlocked &&
        settings.lockType != LockType.NONE

    if (appLocked) {
        SecurityLockOverlay(
            title = "1DM Clone Locked",
            subtitle = "Authenticate to access browser & downloads.",
            lockType = settings.lockType,
            expectedHash = settings.lockSecretHash,
            allowDismiss = false,
            onUnlocked = viewModel::unlockApp
        )
        return
    }

    BackHandler(
        enabled = destination != MainDestination.BROWSER || activeTab.canGoBack || !activeTab.isHome
    ) {
        if (destination != MainDestination.BROWSER) {
            viewModel.selectDestination(MainDestination.BROWSER)
        } else {
            viewModel.goBack()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                MainDestination.entries.forEach { item ->
                    val selected = destination == item
                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.selectDestination(item) },
                        icon = {
                            when (item) {
                                MainDestination.BROWSER -> Icon(Icons.Rounded.Public, contentDescription = item.label)
                                MainDestination.DOWNLOADS -> {
                                    if (activeDownloadCount > 0) {
                                        BadgedBox(badge = { Badge { Text(activeDownloadCount.toString()) } }) {
                                            Icon(Icons.Rounded.Download, contentDescription = item.label)
                                        }
                                    } else {
                                        Icon(Icons.Rounded.Download, contentDescription = item.label)
                                    }
                                }
                                MainDestination.FILES -> Icon(Icons.Rounded.Folder, contentDescription = item.label)
                                MainDestination.SETTINGS -> Icon(Icons.Rounded.Settings, contentDescription = item.label)
                            }
                        },
                        label = { Text(item.label) },
                        modifier = Modifier.testTag("nav_tab_${item.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (destination) {
                MainDestination.BROWSER -> {
                    BrowserTabScreen(
                        viewModel = viewModel,
                        activeTab = activeTab,
                        tabs = tabs,
                        addressInput = addressInput,
                        settings = settings,
                        matchedApp = matchedApp,
                        sniffedMedia = activeSniffedMedia,
                        blockedAdsCount = blockedAdsCount,
                        bookmarks = bookmarks,
                        history = history,
                        onShowMessage = { msg -> coroutineScope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
                MainDestination.DOWNLOADS -> {
                    DownloadsDashboardScreen(
                        viewModel = viewModel,
                        downloads = allDownloads,
                        speedHistory = speedHistory,
                        totalSpeedBytesPerSec = totalSpeedBytesPerSec,
                        isVaultUnlocked = isPrivateVaultUnlocked || !settings.appLockEnabled
                    )
                }
                MainDestination.FILES -> {
                    FilesScreen(
                        viewModel = viewModel,
                        downloads = allDownloads,
                        settings = settings,
                        isPrivateVaultUnlocked = isPrivateVaultUnlocked || !settings.appLockEnabled,
                        onShowMessage = { msg -> coroutineScope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
                MainDestination.SETTINGS -> {
                    SettingsScreen(
                        viewModel = viewModel,
                        settings = settings,
                        adblockRules = adblockRules,
                        onShowMessage = { msg -> coroutineScope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
            }
        }
    }

    newDownloadDraft?.let { draft ->
        NewDownloadDialog(
            draft = draft,
            defaultThreads = settings.defaultThreadCount,
            onDismiss = viewModel::dismissDownloadDialog,
            onConfirm = { url, fileName, format, threadCount, speedLimitKbps, selectedVariant, selectedTorrentFiles, sequentialTorrent, scheduleDelayMinutes, isLocked ->
                ensureNotificationPermissionIfNeeded()
                viewModel.startDownloadFromDraft(
                    url = url,
                    fileName = fileName,
                    format = format,
                    threadCount = threadCount,
                    speedLimitKbps = speedLimitKbps,
                    selectedVariant = selectedVariant,
                    selectedTorrentFiles = selectedTorrentFiles,
                    sequentialTorrent = sequentialTorrent,
                    scheduleDelayMinutes = scheduleDelayMinutes,
                    isLocked = isLocked
                )
            }
        )
    }
}
