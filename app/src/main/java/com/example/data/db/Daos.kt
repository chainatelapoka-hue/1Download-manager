package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAtMillis DESC")
    fun observeAllDownloads(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadTaskEntity?

    @Query("SELECT * FROM downloads WHERE status = :status ORDER BY createdAtMillis ASC")
    suspend fun getByStatus(status: String): List<DownloadTaskEntity>

    @Query("SELECT COUNT(*) FROM downloads WHERE status = 'ACTIVE'")
    suspend fun countActive(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: DownloadTaskEntity): Long

    @Update
    suspend fun update(task: DownloadTaskEntity)

    @Query(
        "UPDATE downloads SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, " +
            "speedBytesPerSec = :speedBytesPerSec, etaSeconds = :etaSeconds, partsStateJson = :partsStateJson WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Long,
        partsStateJson: String
    )

    @Query(
        "UPDATE downloads SET status = :status, speedBytesPerSec = 0, etaSeconds = -1, errorMessage = :errorMessage WHERE id = :id"
    )
    suspend fun updateStatus(id: Long, status: String, errorMessage: String?)

    @Query("UPDATE downloads SET refreshedUrl = :newUrl, status = 'QUEUED', errorMessage = NULL WHERE id = :id")
    suspend fun refreshUrl(id: Long, newUrl: String)

    @Query("UPDATE downloads SET isLocked = :locked WHERE id = :id")
    suspend fun setLocked(id: Long, locked: Boolean)

    @Query("UPDATE downloads SET md5 = :md5, sha1 = :sha1, sha256 = :sha256 WHERE id = :id")
    suspend fun updateChecksums(id: Long, md5: String, sha1: String, sha256: String)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BrowserDataDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAtMillis DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("SELECT * FROM history ORDER BY visitedAtMillis DESC LIMIT 200")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: HistoryEntity)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteHistoryItem(id: Long)

    @Query("SELECT * FROM adblock_rules ORDER BY isBuiltIn ASC, id DESC")
    fun observeAdblockRules(): Flow<List<AdblockRuleEntity>>

    @Query("SELECT COUNT(*) FROM adblock_rules")
    suspend fun countAdblockRules(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdblockRule(rule: AdblockRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdblockRules(rules: List<AdblockRuleEntity>)

    @Query("UPDATE adblock_rules SET isEnabled = :enabled WHERE id = :id")
    suspend fun setAdblockRuleEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM adblock_rules WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomAdblockRule(id: Long)

    @Query("SELECT * FROM browser_tabs ORDER BY sortOrder ASC")
    suspend fun getSavedTabs(): List<BrowserTabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTab(tab: BrowserTabEntity)

    @Query("DELETE FROM browser_tabs WHERE id = :id")
    suspend fun deleteTab(id: String)
}
