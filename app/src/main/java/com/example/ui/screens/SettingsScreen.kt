package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AppSettings
import com.example.data.db.AdblockRuleEntity
import com.example.model.DohProvider
import com.example.model.PostScheduleAction
import com.example.model.ThemeMode
import com.example.model.UserAgentMode
import com.example.ui.MainViewModel
import com.example.ui.components.AdblockRulesSheet
import com.example.ui.components.ChangelogSheet
import com.example.ui.components.LockSetupDialog
import com.example.ui.components.SearchEnginePickerSheet
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    settings: AppSettings,
    adblockRules: List<AdblockRuleEntity>,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var showEngineSheet by remember { mutableStateOf(false) }
    var showAdblockSheet by remember { mutableStateOf(false) }
    var showChangelogSheet by remember { mutableStateOf(false) }
    var showLockDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var customUaDraft by remember(settings.customUserAgent) { mutableStateOf(settings.customUserAgent) }
    var globalLimitDraft by remember(settings.globalSpeedLimitKbps) {
        mutableStateOf(if (settings.globalSpeedLimitKbps > 0) settings.globalSpeedLimitKbps.toString() else "")
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess
            if (persisted) {
                viewModel.setCustomDownloadTreeUri(uri.toString())
                onShowMessage("Custom download folder set")
            } else {
                // Without a persisted grant the folder stops working after a restart; don't save it.
                onShowMessage("This folder can't be saved. Please pick another folder.")
            }
        }
    }

    val importTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            viewModel.importLinksFromText(content)
        }
    }

    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(viewModel.exportAllLinksText())
                }
                onShowMessage("Download links exported")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings & Engine", style = MaterialTheme.typography.headlineSmall)

        // Theme Mode: Light / Dark / AMOLED
        SectionCard(title = "Appearance Theme") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("theme_${mode.id}")
                    )
                }
            }
        }

        // Downloader & Queue Controls
        SectionCard(title = "Multi-Threaded Downloader & Queue") {
            Text("Default Parallel Parts: ${settings.defaultThreadCount} / 32", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = settings.defaultThreadCount.toFloat(),
                onValueChange = { viewModel.setDefaultThreadCount(it.roundToInt()) },
                valueRange = 1f..32f,
                steps = 30
            )
            Text("Max Simultaneous Downloads: ${settings.maxConcurrentDownloads}", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = settings.maxConcurrentDownloads.toFloat(),
                onValueChange = { viewModel.setMaxConcurrentDownloads(it.roundToInt()) },
                valueRange = 1f..8f,
                steps = 6
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = globalLimitDraft,
                    onValueChange = { globalLimitDraft = it.filter { c -> c.isDigit() } },
                    label = { Text("Global Speed Limit (KB/s)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    viewModel.setGlobalSpeedLimitKbps(globalLimitDraft.toIntOrNull() ?: 0)
                    onShowMessage("Speed limit updated")
                }) { Text("Save") }
            }
            ToggleSetting("Auto-Retry on Network Failure", settings.autoRetryOnFailure, viewModel::setAutoRetryOnFailure)
            ToggleSetting("Clipboard Link Monitor", settings.clipboardMonitorEnabled, viewModel::setClipboardMonitor)

            Text("After Scheduled Queue Finishes", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PostScheduleAction.entries.forEach { action ->
                    FilterChip(
                        selected = settings.postScheduleAction == action,
                        onClick = { viewModel.setPostScheduleAction(action) },
                        label = { Text(action.label) }
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = "Directory: ${settings.customDownloadTreeUri ?: "Default Downloads/1DMClone"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { launchPickerSafely(onShowMessage) { folderPicker.launch(null) } },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Pick SD / Folder")
                }
                if (settings.customDownloadTreeUri != null) {
                    TextButton(onClick = { viewModel.setCustomDownloadTreeUri(null) }) { Text("Reset") }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showImportDialog = true }, modifier = Modifier.weight(1f)) {
                    Text("Paste Links")
                }
                OutlinedButton(onClick = { launchPickerSafely(onShowMessage) { importTxtLauncher.launch(arrayOf("text/plain", "*/*")) } }, modifier = Modifier.weight(1f)) {
                    Text("Import .txt")
                }
                OutlinedButton(onClick = { launchPickerSafely(onShowMessage) { exportTxtLauncher.launch("1dm_links.txt") } }, modifier = Modifier.weight(1f)) {
                    Text("Export")
                }
            }
        }

        // Browser, Ad-blocker, DoH & User-Agent
        SectionCard(title = "Browser, Ad-Blocker & Privacy") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Search Engine: ${settings.selectedEngine.displayName}", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { showEngineSheet = true }) { Text("Change") }
            }
            Text("User-Agent Mode", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UserAgentMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.userAgentMode == mode,
                        onClick = { viewModel.setUserAgentMode(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }
            if (settings.userAgentMode == UserAgentMode.CUSTOM) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customUaDraft,
                        onValueChange = { customUaDraft = it },
                        label = { Text("Custom User-Agent String") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { viewModel.setCustomUserAgent(customUaDraft); onShowMessage("Custom User-Agent saved") }) {
                        Text("Apply")
                    }
                }
            }

            ToggleSetting("Integrated Ad-Blocker & Popup Guard", settings.adblockEnabled, viewModel::setAdblockEnabled)
            OutlinedButton(onClick = { showAdblockSheet = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Manage Ad-Blocker Rules (${adblockRules.count { it.isEnabled }} active)")
            }

            ToggleSetting("Force HTTPS Everywhere", settings.forceHttps, viewModel::setForceHttps)
            ToggleSetting("DNS-over-HTTPS (DoH)", settings.dohEnabled, viewModel::setDohEnabled)
            if (settings.dohEnabled) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DohProvider.entries.forEach { provider ->
                        FilterChip(
                            selected = settings.dohProvider == provider,
                            onClick = { viewModel.setDohProvider(provider) },
                            label = { Text(provider.label) }
                        )
                    }
                }
            }
            ToggleSetting("Web Page Dark Mode", settings.webDarkMode, viewModel::setWebDarkMode)
            ToggleSetting("Detect Installed Native Apps", settings.detectExternalApps, viewModel::setDetectExternalApps)
        }

        // Security Lock & Maintenance
        SectionCard(title = "Security & App Info") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("App & Vault Lock", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (settings.appLockEnabled) {
                            "${settings.lockType.label} (${if (settings.lockPrivateFolderOnly) "Vault only" else "Whole app"})"
                        } else "Disabled",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = { showLockDialog = true }, modifier = Modifier.testTag("configure_lock_button")) {
                    Text("Configure")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::clearWebCache, modifier = Modifier.weight(1f)) {
                    Text("Clear Web Cache")
                }
                OutlinedButton(onClick = { showChangelogSheet = true }, modifier = Modifier.weight(1f)) {
                    Text("Changelog")
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showEngineSheet) {
        SearchEnginePickerSheet(
            selectedEngine = settings.selectedEngine,
            onSelectEngine = { viewModel.setSearchEngine(it); showEngineSheet = false },
            onDismiss = { showEngineSheet = false }
        )
    }

    if (showAdblockSheet) {
        AdblockRulesSheet(
            rules = adblockRules,
            onAddRule = viewModel::addAdblockRule,
            onToggleRule = viewModel::setAdblockRuleEnabled,
            onDeleteCustomRule = viewModel::deleteCustomAdblockRule,
            onDismiss = { showAdblockSheet = false }
        )
    }

    if (showChangelogSheet) {
        val html = remember { viewModel.homepageRenderer.loadChangelogHtml() }
        ChangelogSheet(changelogHtml = html, onDismiss = { showChangelogSheet = false })
    }

    if (showLockDialog) {
        LockSetupDialog(
            currentType = settings.lockType,
            currentPrivateOnly = settings.lockPrivateFolderOnly,
            onDismiss = { showLockDialog = false },
            onSave = { enabled, type, secret, privateOnly ->
                viewModel.configureLock(enabled, type, secret, privateOnly)
                showLockDialog = false
                onShowMessage(if (enabled) "Security lock enabled" else "Security lock disabled")
            }
        )
    }

    if (showImportDialog) {
        var bulkLinks by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Bulk Download Links") },
            text = {
                OutlinedTextField(
                    value = bulkLinks,
                    onValueChange = { bulkLinks = it },
                    label = { Text("One URL or Magnet link per line") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.importLinksFromText(bulkLinks)
                    showImportDialog = false
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun ToggleSetting(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Runs a document-picker launch, reporting a message instead of crashing when no picker app exists. */
private inline fun launchPickerSafely(onShowMessage: (String) -> Unit, launch: () -> Unit) {
    try {
        launch()
    } catch (_: android.content.ActivityNotFoundException) {
        onShowMessage("No file picker app is available on this device")
    } catch (_: SecurityException) {
        onShowMessage("File picker is not allowed on this device")
    }
}
