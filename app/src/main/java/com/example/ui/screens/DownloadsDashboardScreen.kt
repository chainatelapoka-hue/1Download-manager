package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.DownloadTaskEntity
import com.example.model.ChecksumResult
import com.example.model.DownloadStatus
import com.example.ui.MainViewModel
import com.example.ui.components.ChecksumVerificationDialog
import com.example.ui.components.MediaPlayerModal
import com.example.ui.components.RefreshLinkDialog
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun DownloadsDashboardScreen(
    viewModel: MainViewModel,
    downloads: List<DownloadTaskEntity>,
    speedHistory: List<Long>,
    totalSpeedBytesPerSec: Long,
    isVaultUnlocked: Boolean
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddUrlDialog by remember { mutableStateOf(false) }
    var refreshTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var speedLimitTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var scheduleTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var checksumTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var checksumResult by remember { mutableStateOf<ChecksumResult?>(null) }
    var isComputingChecksum by remember { mutableStateOf(false) }
    var playerTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val torrentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.prepareTorrentFileFromUri(uri)
    }

    val visibleDownloads = remember(downloads, isVaultUnlocked) {
        downloads.filter { !it.isLocked || isVaultUnlocked }
    }

    val activeList = visibleDownloads.filter { it.status == DownloadStatus.ACTIVE.id }
    val queuedList = visibleDownloads.filter {
        it.status == DownloadStatus.QUEUED.id ||
            it.status == DownloadStatus.PAUSED.id ||
            it.status == DownloadStatus.SCHEDULED.id ||
            it.status == DownloadStatus.FAILED.id
    }
    val completedList = visibleDownloads.filter { it.status == DownloadStatus.COMPLETED.id }

    val shownList = when (selectedTab) {
        0 -> activeList
        1 -> queuedList
        else -> completedList
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Downloads", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "${activeList.size} active • ${queuedList.size} queued • ${completedList.size} done",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(
                    onClick = { torrentPicker.launch(arrayOf("application/x-bittorrent", "*/*")) },
                    modifier = Modifier.testTag("pick_torrent_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Open .torrent file")
                }
                Button(
                    onClick = { showAddUrlDialog = true },
                    modifier = Modifier.testTag("add_download_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        // Real-Time Speed Graph Dashboard Card
        SpeedGraphCard(
            speedHistory = speedHistory,
            currentSpeedBytesPerSec = totalSpeedBytesPerSec,
            activeCount = activeList.size,
            queuedCount = queuedList.size,
            completedCount = completedList.size
        )

        Spacer(modifier = Modifier.height(8.dp))

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Active (${activeList.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Queued (${queuedList.size})") }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Completed (${completedList.size})") }
            )
        }

        if (shownList.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = when (selectedTab) {
                            0 -> "No active downloads right now"
                            1 -> "Queue is empty"
                            else -> "No completed downloads yet"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap Add to start an HTTP, HLS (.m3u8), DASH (.mpd), or Magnet download.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shownList, key = { it.id }) { task ->
                    DownloadTaskCard(
                        task = task,
                        onPause = { viewModel.downloadController.pauseDownload(task.id) },
                        onResume = { viewModel.downloadController.resumeDownload(task.id) },
                        onRetry = { viewModel.downloadController.retryDownload(task.id) },
                        onCancel = { viewModel.downloadController.cancelAndDeleteDownload(task.id) },
                        onRefreshLink = { refreshTask = task },
                        onSetSpeedLimit = { speedLimitTask = task },
                        onSchedule = { scheduleTask = task },
                        onToggleLock = { viewModel.toggleDownloadLock(task) },
                        onVerifyChecksum = {
                            checksumTask = task
                            checksumResult = null
                            isComputingChecksum = true
                            coroutineScope.launch {
                                checksumResult = viewModel.verifyFileChecksums(task)
                                isComputingChecksum = false
                            }
                        },
                        onPlay = { playerTask = task }
                    )
                }
            }
        }
    }

    if (showAddUrlDialog) {
        var inputUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddUrlDialog = false },
            title = { Text("Add Download URL") },
            text = {
                OutlinedTextField(
                    value = inputUrl,
                    onValueChange = { inputUrl = it },
                    label = { Text("HTTP, HLS (.m3u8), DASH (.mpd), or Magnet") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (inputUrl.isNotBlank()) {
                            showAddUrlDialog = false
                            viewModel.prepareDownloadDialog(inputUrl)
                        }
                    }
                ) { Text("Next") }
            },
            dismissButton = {
                TextButton(onClick = { showAddUrlDialog = false }) { Text("Cancel") }
            }
        )
    }

    refreshTask?.let { task ->
        RefreshLinkDialog(
            task = task,
            onDismiss = { refreshTask = null },
            onConfirm = { newUrl ->
                viewModel.downloadController.refreshExpiredLink(task.id, newUrl)
                refreshTask = null
            }
        )
    }

    speedLimitTask?.let { task ->
        var limitStr by remember { mutableStateOf(if (task.speedLimitKbps > 0) task.speedLimitKbps.toString() else "") }
        AlertDialog(
            onDismissRequest = { speedLimitTask = null },
            title = { Text("File Speed Limiter") },
            text = {
                OutlinedTextField(
                    value = limitStr,
                    onValueChange = { limitStr = it.filter { c -> c.isDigit() } },
                    label = { Text("Limit in KB/s (0 or blank = unlimited)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.downloadController.updateTaskSpeedLimit(task.id, limitStr.toIntOrNull() ?: 0)
                    speedLimitTask = null
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { speedLimitTask = null }) { Text("Cancel") } }
        )
    }

    scheduleTask?.let { task ->
        var delayMins by remember { mutableStateOf("15") }
        AlertDialog(
            onDismissRequest = { scheduleTask = null },
            title = { Text("Schedule Download") },
            text = {
                OutlinedTextField(
                    value = delayMins,
                    onValueChange = { delayMins = it.filter { c -> c.isDigit() } },
                    label = { Text("Start after minutes") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val mins = (delayMins.toIntOrNull() ?: 5).coerceAtLeast(1)
                    viewModel.downloadController.scheduleDownload(
                        task.id,
                        System.currentTimeMillis() + mins * 60_000L
                    )
                    scheduleTask = null
                }) { Text("Schedule") }
            },
            dismissButton = { TextButton(onClick = { scheduleTask = null }) { Text("Cancel") } }
        )
    }

    checksumTask?.let { task ->
        ChecksumVerificationDialog(
            fileName = task.fileName,
            result = checksumResult,
            isComputing = isComputingChecksum,
            onDismiss = { checksumTask = null }
        )
    }

    playerTask?.let { task ->
        val file = File(task.localFilePath)
        if (file.exists()) {
            MediaPlayerModal(
                title = task.fileName,
                mediaUri = Uri.fromFile(file),
                onDismiss = { playerTask = null }
            )
        } else {
            playerTask = null
        }
    }
}

@Composable
private fun SpeedGraphCard(
    speedHistory: List<Long>,
    currentSpeedBytesPerSec: Long,
    activeCount: Int,
    queuedCount: Int,
    completedCount: Int
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val fillBrush = Brush.verticalGradient(
        colors = listOf(lineColor.copy(alpha = 0.35f), Color.Transparent)
    )

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = formatSpeed(currentSpeedBytesPerSec),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "A:$activeCount  Q:$queuedCount  C:$completedCount",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Canvas(modifier = Modifier.fillMaxWidth().height(56.dp)) {
                val maxVal = (speedHistory.maxOrNull() ?: 0L).coerceAtLeast(1024L).toFloat()
                val stepX = if (speedHistory.size > 1) size.width / (speedHistory.size - 1) else size.width
                val linePath = Path()
                val fillPath = Path()

                speedHistory.forEachIndexed { idx, value ->
                    val x = idx * stepX
                    val y = size.height - ((value.toFloat() / maxVal) * (size.height - 6f)) - 3f
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, size.height)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (idx == speedHistory.lastIndex) {
                        fillPath.lineTo(x, size.height)
                        fillPath.close()
                    }
                }
                drawPath(path = fillPath, brush = fillBrush)
                drawPath(path = linePath, color = lineColor, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
                drawLine(
                    color = lineColor.copy(alpha = 0.2f),
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.5f
                )
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onRefreshLink: () -> Unit,
    onSetSpeedLimit: () -> Unit,
    onSchedule: () -> Unit,
    onToggleLock: () -> Unit,
    onVerifyChecksum: () -> Unit,
    onPlay: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${task.format} • ${task.threadCount}T • ${task.status}" +
                            if (task.speedLimitKbps > 0) " • Cap ${task.speedLimitKbps} KB/s" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when (DownloadStatus.fromId(task.status)) {
                    DownloadStatus.ACTIVE -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.QUEUED, DownloadStatus.SCHEDULED -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume")
                        }
                    }
                    DownloadStatus.FAILED -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry")
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        if (task.category == "VIDEOS" || task.category == "MUSIC") {
                            IconButton(onClick = onPlay) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play media", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Download options")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Smart Link Refresh") },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = { menuExpanded = false; onRefreshLink() }
                        )
                        DropdownMenuItem(
                            text = { Text("Set Speed Limit") },
                            leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                            onClick = { menuExpanded = false; onSetSpeedLimit() }
                        )
                        DropdownMenuItem(
                            text = { Text("Schedule Start") },
                            leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
                            onClick = { menuExpanded = false; onSchedule() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (task.isLocked) "Unlock from Vault" else "Move to Locked Vault") },
                            leadingIcon = { Icon(if (task.isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null) },
                            onClick = { menuExpanded = false; onToggleLock() }
                        )
                        if (task.status == DownloadStatus.COMPLETED.id) {
                            DropdownMenuItem(
                                text = { Text("Verify Checksum") },
                                leadingIcon = { Icon(Icons.Rounded.Verified, contentDescription = null) },
                                onClick = { menuExpanded = false; onVerifyChecksum() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Cancel & Delete") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = { menuExpanded = false; onCancel() }
                        )
                    }
                }
            }

            if (task.status != DownloadStatus.COMPLETED.id) {
                LinearProgressIndicator(
                    progress = { task.progressFraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val sizeLabel = if (task.totalBytes > 0) {
                    "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}"
                } else {
                    formatBytes(task.downloadedBytes)
                }
                Text(text = sizeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                val rightLabel = when (task.status) {
                    DownloadStatus.ACTIVE.id -> "${formatSpeed(task.speedBytesPerSec)} • ETA ${formatEta(task.etaSeconds)}"
                    DownloadStatus.FAILED.id -> task.errorMessage ?: "Failed"
                    DownloadStatus.COMPLETED.id -> "Completed"
                    else -> task.status
                }
                Text(
                    text = rightLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == DownloadStatus.FAILED.id) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> "%.2f GB".format(bytes / gb)
        bytes >= mb -> "%.1f MB".format(bytes / mb)
        bytes >= kb -> "%.0f KB".format(bytes / kb)
        else -> "$bytes B"
    }
}

fun formatSpeed(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

fun formatEta(seconds: Long): String {
    if (seconds < 0L) return "--"
    val mins = seconds / 60
    val secs = seconds % 60
    return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
}
