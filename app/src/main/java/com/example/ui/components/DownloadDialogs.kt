package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.DownloadTaskEntity
import com.example.model.ChecksumResult
import com.example.model.DownloadFormat
import com.example.model.LockType
import com.example.model.MediaFileInfo
import com.example.model.StreamVariant
import com.example.ui.NewDownloadDraft
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewDownloadDialog(
    draft: NewDownloadDraft,
    defaultThreads: Int,
    onDismiss: () -> Unit,
    onConfirm: (
        url: String,
        fileName: String,
        format: DownloadFormat,
        threadCount: Int,
        speedLimitKbps: Int,
        selectedVariant: StreamVariant?,
        selectedTorrentFiles: List<Int>,
        sequentialTorrent: Boolean,
        scheduleDelayMinutes: Int?,
        isLocked: Boolean
    ) -> Unit
) {
    var url by remember(draft.url) { mutableStateOf(draft.url) }
    var fileName by remember(draft.suggestedName) { mutableStateOf(draft.suggestedName) }
    var threadCount by remember { mutableIntStateOf(defaultThreads.coerceIn(1, 32)) }
    var speedLimitText by remember { mutableStateOf("") }
    var selectedVariant by remember(draft.variants) { mutableStateOf(draft.variants.firstOrNull()) }
    var scheduleMinutes by remember { mutableStateOf<Int?>(null) }
    var isLocked by remember { mutableStateOf(false) }
    var sequentialTorrent by remember { mutableStateOf(true) }

    val selectedTorrentIndexes = remember(draft.torrentInfo) {
        mutableStateListOf<Int>().apply {
            draft.torrentInfo?.files?.forEach { add(it.index) }
        }
    }

    LaunchedEffect(draft.variants) {
        if (selectedVariant == null && draft.variants.isNotEmpty()) {
            selectedVariant = draft.variants.first()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New ${draft.format.label} Download") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Download URL / Magnet") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Multi-thread slider (1..32)
                Column {
                    Text(
                        text = "Parallel Parts (Threads): $threadCount / 32",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = threadCount.toFloat(),
                        onValueChange = { threadCount = it.roundToInt().coerceIn(1, 32) },
                        valueRange = 1f..32f,
                        steps = 30
                    )
                }

                OutlinedTextField(
                    value = speedLimitText,
                    onValueChange = { speedLimitText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Speed Limit (KB/s, blank = unlimited)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // File details (size, quality, pixels) for direct links
                if (draft.format == DownloadFormat.DIRECT) {
                    FileDetailsCard(info = draft.fileInfo, loading = draft.isLoadingFileInfo)
                }

                // HLS / DASH Resolution Selector
                if (draft.format == DownloadFormat.HLS || draft.format == DownloadFormat.DASH) {
                    Text("Stream Resolution / Quality", style = MaterialTheme.typography.titleSmall)
                    if (draft.isLoadingMetadata) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                            Text("Parsing playlist variants...", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (draft.variants.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            draft.variants.forEach { variant ->
                                FilterChip(
                                    selected = selectedVariant == variant,
                                    onClick = { selectedVariant = variant },
                                    label = { Text(variant.label) }
                                )
                            }
                        }
                    }
                }

                // Torrent Selective Files & Sequential Streaming
                draft.torrentInfo?.let { info ->
                    Text("Torrent Info-Hash: ${info.infoHashHex.take(12)}...", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sequentialTorrent, onCheckedChange = { sequentialTorrent = it })
                        Text("Sequential download (stream while downloading)", style = MaterialTheme.typography.bodySmall)
                    }
                    info.files.take(6).forEach { fileEntry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = selectedTorrentIndexes.contains(fileEntry.index),
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        if (!selectedTorrentIndexes.contains(fileEntry.index)) selectedTorrentIndexes.add(fileEntry.index)
                                    } else {
                                        selectedTorrentIndexes.remove(fileEntry.index)
                                    }
                                }
                            )
                            Text(
                                text = fileEntry.path,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Scheduler Presets
                Text("Schedule Start", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null to "Now", 5 to "+5m", 30 to "+30m", 60 to "+1h").forEach { (mins, label) ->
                        FilterChip(
                            selected = scheduleMinutes == mins,
                            onClick = { scheduleMinutes = mins },
                            label = { Text(label) }
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isLocked, onCheckedChange = { isLocked = it })
                    Text("Hide in Private Locked Vault", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        url,
                        fileName,
                        draft.format,
                        threadCount,
                        speedLimitText.toIntOrNull() ?: 0,
                        selectedVariant,
                        selectedTorrentIndexes.toList(),
                        sequentialTorrent,
                        scheduleMinutes,
                        isLocked
                    )
                },
                modifier = Modifier.testTag("confirm_new_download_button")
            ) {
                Text(if (scheduleMinutes == null) "Start" else "Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RefreshLinkDialog(
    task: DownloadTaskEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var newUrl by remember { mutableStateOf(task.activeUrl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart Link Refresh") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste a fresh URL for \"${task.fileName}\" to resume without losing downloaded parts.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = newUrl,
                    onValueChange = { newUrl = it },
                    label = { Text("Updated Download URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { if (newUrl.isNotBlank()) onConfirm(newUrl) }) {
                Text("Refresh & Resume")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ChecksumVerificationDialog(
    fileName: String,
    result: ChecksumResult?,
    isComputing: Boolean,
    onDismiss: () -> Unit
) {
    var expectedHash by remember { mutableStateOf("") }
    val normalizedExpected = expectedHash.trim().lowercase()
    val matches = result != null && normalizedExpected.isNotEmpty() && (
        result.md5.equals(normalizedExpected, true) ||
            result.sha1.equals(normalizedExpected, true) ||
            result.sha256.equals(normalizedExpected, true)
        )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Checksum Verification") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (isComputing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp)
                        Text("Computing MD5, SHA-1 & SHA-256...")
                    }
                } else if (result != null) {
                    Text("MD5:\n${result.md5}", style = MaterialTheme.typography.labelMedium)
                    Text("SHA-1:\n${result.sha1}", style = MaterialTheme.typography.labelMedium)
                    Text("SHA-256:\n${result.sha256}", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = expectedHash,
                        onValueChange = { expectedHash = it },
                        label = { Text("Compare expected hash") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (normalizedExpected.isNotEmpty()) {
                        Text(
                            text = if (matches) "Hash matches!" else "Hash does not match",
                            color = if (matches) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                } else {
                    Text("File is not yet available on disk.", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun LockSetupDialog(
    currentType: LockType,
    currentPrivateOnly: Boolean,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, type: LockType, rawSecret: String?, privateOnly: Boolean) -> Unit
) {
    var selectedType by remember { mutableStateOf(if (currentType == LockType.NONE) LockType.PIN else currentType) }
    var privateOnly by remember { mutableStateOf(currentPrivateOnly) }
    var pinInput by remember { mutableStateOf("") }
    var patternSecret by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Security & Vault Lock") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(LockType.PIN, LockType.PATTERN, LockType.BIOMETRIC).forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.label.substringBefore(" ")) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = privateOnly, onCheckedChange = { privateOnly = it })
                    Text("Lock Private Vault folder only (leave app unlocked)", style = MaterialTheme.typography.bodySmall)
                }
                when (selectedType) {
                    LockType.PIN -> {
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 6) pinInput = it.filter { c -> c.isDigit() } },
                            label = { Text("Set 4–6 digit PIN") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    LockType.PATTERN -> {
                        PatternGrid(onPatternComplete = { patternSecret = it })
                        if (patternSecret.isNotEmpty()) {
                            Text("Pattern recorded!", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    LockType.BIOMETRIC -> {
                        Text("Uses device Fingerprint / BiometricPrompt authentication.", style = MaterialTheme.typography.bodySmall)
                    }
                    LockType.NONE -> Unit
                }
            }
        },
        confirmButton = {
            val canSave = when (selectedType) {
                LockType.PIN -> pinInput.length >= 4
                LockType.PATTERN -> patternSecret.isNotEmpty()
                LockType.BIOMETRIC -> true
                LockType.NONE -> true
            }
            Button(
                enabled = canSave,
                onClick = {
                    val secret = when (selectedType) {
                        LockType.PIN -> pinInput
                        LockType.PATTERN -> patternSecret
                        else -> null
                    }
                    onSave(true, selectedType, secret, privateOnly)
                }
            ) { Text("Enable Lock") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(false, LockType.NONE, null, false) }) {
                    Text("Disable")
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun FileDetailsCard(info: MediaFileInfo?, loading: Boolean) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth().testTag("file_details_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("File details", style = MaterialTheme.typography.titleSmall)
            if (loading || info == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                    Text("Checking size and quality…", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                info.detailRows().forEach { (label, value) ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(84.dp)
                        )
                        Text(text = value, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
