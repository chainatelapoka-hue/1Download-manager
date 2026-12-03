package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.AppSettings
import com.example.data.db.DownloadTaskEntity
import com.example.model.ChecksumResult
import com.example.model.DownloadStatus
import com.example.model.FileCategory
import com.example.model.LockType
import com.example.ui.MainViewModel
import com.example.ui.components.ChecksumVerificationDialog
import com.example.ui.components.MediaPlayerModal
import com.example.ui.components.SecurityLockOverlay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FilesScreen(
    viewModel: MainViewModel,
    downloads: List<DownloadTaskEntity>,
    settings: AppSettings,
    isPrivateVaultUnlocked: Boolean,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedCategory by remember { mutableStateOf(FileCategory.ALL) }
    var showPrivateVaultOnly by remember { mutableStateOf(false) }
    var showVaultAuthPrompt by remember { mutableStateOf(false) }
    var playerTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var checksumTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var checksumResult by remember { mutableStateOf<ChecksumResult?>(null) }
    var isComputingChecksum by remember { mutableStateOf(false) }

    val completedFiles = downloads.filter { it.status == DownloadStatus.COMPLETED.id }
    val filteredFiles = remember(completedFiles, selectedCategory, showPrivateVaultOnly, isPrivateVaultUnlocked) {
        if (showPrivateVaultOnly) {
            if (isPrivateVaultUnlocked) completedFiles.filter { it.isLocked } else emptyList()
        } else {
            completedFiles.filter { task ->
                (!task.isLocked || isPrivateVaultUnlocked) &&
                    (selectedCategory == FileCategory.ALL || task.category == selectedCategory.id)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("File Manager", style = MaterialTheme.typography.headlineSmall)
            if (showPrivateVaultOnly && isPrivateVaultUnlocked && settings.appLockEnabled) {
                IconButton(onClick = { viewModel.lockPrivateVault(); showPrivateVaultOnly = false }) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Lock private vault")
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(FileCategory.entries) { category ->
                FilterChip(
                    selected = !showPrivateVaultOnly && selectedCategory == category,
                    onClick = { showPrivateVaultOnly = false; selectedCategory = category },
                    label = { Text(category.label) }
                )
            }
            item {
                FilterChip(
                    selected = showPrivateVaultOnly,
                    onClick = {
                        if (settings.appLockEnabled && settings.lockType != LockType.NONE && !isPrivateVaultUnlocked) {
                            showVaultAuthPrompt = true
                        } else {
                            showPrivateVaultOnly = true
                        }
                    },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Locked Vault") }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredFiles.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = if (showPrivateVaultOnly) "No locked files in Private Vault." else "No files in this category yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredFiles, key = { it.id }) { task ->
                    val category = FileCategory.fromId(task.category)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when (category) {
                                    FileCategory.VIDEOS -> Icons.Rounded.VideoFile
                                    FileCategory.MUSIC -> Icons.Rounded.AudioFile
                                    FileCategory.DOCUMENTS -> Icons.Rounded.Description
                                    FileCategory.ARCHIVES -> Icons.Rounded.Archive
                                    FileCategory.APKS -> Icons.Rounded.Android
                                    else -> Icons.Rounded.InsertDriveFile
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${formatBytes(task.totalBytes)} • ${category.label}" +
                                        if (task.isLocked) " • Locked" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (category == FileCategory.VIDEOS || category == FileCategory.MUSIC) {
                                IconButton(onClick = { playerTask = task }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play in media player", tint = MaterialTheme.colorScheme.primary)
                                }
                            } else if (category == FileCategory.ARCHIVES) {
                                IconButton(onClick = { viewModel.extractArchiveTask(task) }) {
                                    Icon(Icons.Rounded.FolderZip, contentDescription = "Extract archive", tint = MaterialTheme.colorScheme.primary)
                                }
                            }

                            IconButton(onClick = {
                                checksumTask = task
                                checksumResult = null
                                isComputingChecksum = true
                                coroutineScope.launch {
                                    checksumResult = viewModel.verifyFileChecksums(task)
                                    isComputingChecksum = false
                                }
                            }) {
                                Icon(Icons.Rounded.Verified, contentDescription = "Verify checksum")
                            }

                            IconButton(onClick = { viewModel.toggleDownloadLock(task) }) {
                                Icon(
                                    if (task.isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                    contentDescription = "Toggle vault lock"
                                )
                            }

                            IconButton(onClick = {
                                val file = File(task.localFilePath)
                                if (!file.exists()) {
                                    onShowMessage("File missing on disk")
                                } else {
                                    runCatching {
                                        val contentUri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(contentUri, task.mimeType)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Open file"))
                                    }.onFailure {
                                        onShowMessage("No external viewer for this file type")
                                    }
                                }
                            }) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open file")
                            }

                            IconButton(onClick = { viewModel.downloadController.cancelAndDeleteDownload(task.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete file")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showVaultAuthPrompt) {
        SecurityLockOverlay(
            title = "Unlock Private Vault",
            subtitle = "Authenticate to view locked downloads.",
            lockType = settings.lockType,
            expectedHash = settings.lockSecretHash,
            allowDismiss = true,
            onUnlocked = {
                viewModel.unlockPrivateVault()
                showVaultAuthPrompt = false
                showPrivateVaultOnly = true
            },
            onDismiss = { showVaultAuthPrompt = false }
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
            onShowMessage("Media file not found")
        }
    }

    checksumTask?.let { task ->
        ChecksumVerificationDialog(
            fileName = task.fileName,
            result = checksumResult,
            isComputing = isComputingChecksum,
            onDismiss = { checksumTask = null }
        )
    }
}
