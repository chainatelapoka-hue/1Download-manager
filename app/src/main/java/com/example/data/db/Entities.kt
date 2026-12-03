package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val refreshedUrl: String? = null,
    val fileName: String,
    val category: String,
    val format: String,
    val status: String,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val threadCount: Int = 8,
    val speedLimitKbps: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val mimeType: String = "application/octet-stream",
    val localFilePath: String = "",
    val customTreeUri: String? = null,
    val partsStateJson: String = "[]",
    val streamMetadataJson: String = "",
    val md5: String? = null,
    val sha1: String? = null,
    val sha256: String? = null,
    val isLocked: Boolean = false,
    val sequentialDownload: Boolean = false,
    val scheduledAtMillis: Long? = null,
    val retryCount: Int = 0,
    val errorMessage: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val activeUrl: String get() = refreshedUrl?.takeIf { it.isNotBlank() } ?: url
    val progressFraction: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "adblock_rules")
data class AdblockRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false
)

@Entity(tableName = "browser_tabs")
data class BrowserTabEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val isHome: Boolean,
    val sortOrder: Int,
    val createdAtMillis: Long = System.currentTimeMillis()
)
