package com.example.data

import com.example.data.db.AdblockRuleEntity
import com.example.data.db.BookmarkEntity
import com.example.data.db.BrowserDataDao
import com.example.data.db.BrowserTabEntity
import com.example.data.db.DownloadDao
import com.example.data.db.DownloadTaskEntity
import com.example.data.db.HistoryEntity
import kotlinx.coroutines.flow.Flow

class DownloadRepository(
    private val downloadDao: DownloadDao,
    private val browserDataDao: BrowserDataDao
) {
    val allDownloads: Flow<List<DownloadTaskEntity>> = downloadDao.observeAllDownloads()
    val bookmarks: Flow<List<BookmarkEntity>> = browserDataDao.observeBookmarks()
    val history: Flow<List<HistoryEntity>> = browserDataDao.observeHistory()
    val adblockRules: Flow<List<AdblockRuleEntity>> = browserDataDao.observeAdblockRules()

    suspend fun ensureSeededAdblockRules(defaultPatterns: List<String>) {
        if (browserDataDao.countAdblockRules() == 0) {
            browserDataDao.insertAdblockRules(
                defaultPatterns.map { pattern ->
                    AdblockRuleEntity(pattern = pattern, isEnabled = true, isBuiltIn = true)
                }
            )
        }
    }

    suspend fun getDownloadById(id: Long): DownloadTaskEntity? = downloadDao.getById(id)
    suspend fun getDownloadsByStatus(status: String): List<DownloadTaskEntity> = downloadDao.getByStatus(status)
    suspend fun countActiveDownloads(): Int = downloadDao.countActive()
    suspend fun insertDownload(task: DownloadTaskEntity): Long = downloadDao.insert(task)
    suspend fun updateDownload(task: DownloadTaskEntity) = downloadDao.update(task)
    suspend fun updateDownloadProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Long,
        partsStateJson: String
    ) = downloadDao.updateProgress(id, downloadedBytes, totalBytes, speedBytesPerSec, etaSeconds, partsStateJson)

    suspend fun updateDownloadStatus(id: Long, status: String, errorMessage: String? = null) =
        downloadDao.updateStatus(id, status, errorMessage)

    suspend fun refreshDownloadUrl(id: Long, newUrl: String) = downloadDao.refreshUrl(id, newUrl)
    suspend fun setDownloadLocked(id: Long, locked: Boolean) = downloadDao.setLocked(id, locked)
    suspend fun updateChecksums(id: Long, md5: String, sha1: String, sha256: String) =
        downloadDao.updateChecksums(id, md5, sha1, sha256)

    suspend fun deleteDownload(id: Long) = downloadDao.deleteById(id)

    suspend fun addBookmark(title: String, url: String) =
        browserDataDao.insertBookmark(BookmarkEntity(title = title.ifBlank { url }, url = url))

    suspend fun deleteBookmark(id: Long) = browserDataDao.deleteBookmark(id)

    suspend fun recordHistory(title: String, url: String) {
        if (url.startsWith("http://") || url.startsWith("https://")) {
            browserDataDao.insertHistory(HistoryEntity(title = title.ifBlank { url }, url = url))
        }
    }

    suspend fun clearHistory() = browserDataDao.clearHistory()
    suspend fun deleteHistoryItem(id: Long) = browserDataDao.deleteHistoryItem(id)

    suspend fun addAdblockRule(pattern: String) {
        val clean = pattern.trim().lowercase()
        if (clean.isNotEmpty()) {
            browserDataDao.insertAdblockRule(
                AdblockRuleEntity(pattern = clean, isEnabled = true, isBuiltIn = false)
            )
        }
    }

    suspend fun setAdblockRuleEnabled(id: Long, enabled: Boolean) =
        browserDataDao.setAdblockRuleEnabled(id, enabled)

    suspend fun deleteCustomAdblockRule(id: Long) = browserDataDao.deleteCustomAdblockRule(id)

    suspend fun getSavedTabs(): List<BrowserTabEntity> = browserDataDao.getSavedTabs()
    suspend fun saveTab(tab: BrowserTabEntity) = browserDataDao.upsertTab(tab)
    suspend fun deleteSavedTab(id: String) = browserDataDao.deleteTab(id)
}
