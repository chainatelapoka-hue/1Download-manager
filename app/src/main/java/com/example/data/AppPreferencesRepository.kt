package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.DohProvider
import com.example.model.LockType
import com.example.model.PostScheduleAction
import com.example.model.SearchEngine
import com.example.model.ThemeMode
import com.example.model.UserAgentMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "1dm_clone_prefs")

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val selectedEngine: SearchEngine = SearchEngine.GOOGLE,
    val detectExternalApps: Boolean = true,
    val userAgentMode: UserAgentMode = UserAgentMode.MOBILE,
    val customUserAgent: String = "",
    val forceHttps: Boolean = false,
    val dohEnabled: Boolean = false,
    val dohProvider: DohProvider = DohProvider.CLOUDFLARE,
    val adblockEnabled: Boolean = true,
    val webDarkMode: Boolean = false,
    val clipboardMonitorEnabled: Boolean = true,
    val maxConcurrentDownloads: Int = 3,
    val defaultThreadCount: Int = 8,
    val globalSpeedLimitKbps: Int = 0,
    val autoRetryOnFailure: Boolean = true,
    val customDownloadTreeUri: String? = null,
    val appLockEnabled: Boolean = false,
    val lockType: LockType = LockType.NONE,
    val lockSecretHash: String = "",
    val lockPrivateFolderOnly: Boolean = false,
    val postScheduleAction: PostScheduleAction = PostScheduleAction.NONE
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SEARCH_ENGINE_ID = stringPreferencesKey("search_engine_id")
        val DETECT_EXTERNAL_APPS = booleanPreferencesKey("detect_external_apps")
        val USER_AGENT_MODE = stringPreferencesKey("user_agent_mode")
        val CUSTOM_USER_AGENT = stringPreferencesKey("custom_user_agent")
        val FORCE_HTTPS = booleanPreferencesKey("force_https")
        val DOH_ENABLED = booleanPreferencesKey("doh_enabled")
        val DOH_PROVIDER = stringPreferencesKey("doh_provider")
        val ADBLOCK_ENABLED = booleanPreferencesKey("adblock_enabled")
        val WEB_DARK_MODE = booleanPreferencesKey("web_dark_mode")
        val CLIPBOARD_MONITOR = booleanPreferencesKey("clipboard_monitor")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val DEFAULT_THREADS = intPreferencesKey("default_thread_count")
        val GLOBAL_SPEED_LIMIT = intPreferencesKey("global_speed_limit_kbps")
        val AUTO_RETRY = booleanPreferencesKey("auto_retry_on_failure")
        val CUSTOM_TREE_URI = stringPreferencesKey("custom_download_tree_uri")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val LOCK_TYPE = stringPreferencesKey("lock_type")
        val LOCK_SECRET_HASH = stringPreferencesKey("lock_secret_hash")
        val LOCK_PRIVATE_ONLY = booleanPreferencesKey("lock_private_only")
        val POST_SCHEDULE_ACTION = stringPreferencesKey("post_schedule_action")
    }

    val settingsFlow: Flow<AppSettings> = context.appDataStore.data.map { prefs ->
        AppSettings(
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE]),
            selectedEngine = SearchEngine.fromId(prefs[Keys.SEARCH_ENGINE_ID]),
            detectExternalApps = prefs[Keys.DETECT_EXTERNAL_APPS] ?: true,
            userAgentMode = UserAgentMode.fromId(prefs[Keys.USER_AGENT_MODE]),
            customUserAgent = prefs[Keys.CUSTOM_USER_AGENT].orEmpty(),
            forceHttps = prefs[Keys.FORCE_HTTPS] ?: false,
            dohEnabled = prefs[Keys.DOH_ENABLED] ?: false,
            dohProvider = DohProvider.fromId(prefs[Keys.DOH_PROVIDER]),
            adblockEnabled = prefs[Keys.ADBLOCK_ENABLED] ?: true,
            webDarkMode = prefs[Keys.WEB_DARK_MODE] ?: false,
            clipboardMonitorEnabled = prefs[Keys.CLIPBOARD_MONITOR] ?: true,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 3).coerceIn(1, 8),
            defaultThreadCount = (prefs[Keys.DEFAULT_THREADS] ?: 8).coerceIn(1, 32),
            globalSpeedLimitKbps = (prefs[Keys.GLOBAL_SPEED_LIMIT] ?: 0).coerceAtLeast(0),
            autoRetryOnFailure = prefs[Keys.AUTO_RETRY] ?: true,
            customDownloadTreeUri = prefs[Keys.CUSTOM_TREE_URI]?.takeIf { it.isNotBlank() },
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            lockType = LockType.fromId(prefs[Keys.LOCK_TYPE]),
            lockSecretHash = prefs[Keys.LOCK_SECRET_HASH].orEmpty(),
            lockPrivateFolderOnly = prefs[Keys.LOCK_PRIVATE_ONLY] ?: false,
            postScheduleAction = PostScheduleAction.fromId(prefs[Keys.POST_SCHEDULE_ACTION])
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = update { it[Keys.THEME_MODE] = mode.id }
    suspend fun setSearchEngine(engine: SearchEngine) = update { it[Keys.SEARCH_ENGINE_ID] = engine.id }
    suspend fun setDetectExternalApps(enabled: Boolean) = update { it[Keys.DETECT_EXTERNAL_APPS] = enabled }
    suspend fun setUserAgentMode(mode: UserAgentMode) = update { it[Keys.USER_AGENT_MODE] = mode.id }
    suspend fun setCustomUserAgent(ua: String) = update { it[Keys.CUSTOM_USER_AGENT] = ua }
    suspend fun setForceHttps(enabled: Boolean) = update { it[Keys.FORCE_HTTPS] = enabled }
    suspend fun setDohEnabled(enabled: Boolean) = update { it[Keys.DOH_ENABLED] = enabled }
    suspend fun setDohProvider(provider: DohProvider) = update { it[Keys.DOH_PROVIDER] = provider.id }
    suspend fun setAdblockEnabled(enabled: Boolean) = update { it[Keys.ADBLOCK_ENABLED] = enabled }
    suspend fun setWebDarkMode(enabled: Boolean) = update { it[Keys.WEB_DARK_MODE] = enabled }
    suspend fun setClipboardMonitor(enabled: Boolean) = update { it[Keys.CLIPBOARD_MONITOR] = enabled }
    suspend fun setMaxConcurrentDownloads(count: Int) = update { it[Keys.MAX_CONCURRENT] = count.coerceIn(1, 8) }
    suspend fun setDefaultThreadCount(count: Int) = update { it[Keys.DEFAULT_THREADS] = count.coerceIn(1, 32) }
    suspend fun setGlobalSpeedLimitKbps(kbps: Int) = update { it[Keys.GLOBAL_SPEED_LIMIT] = kbps.coerceAtLeast(0) }
    suspend fun setAutoRetryOnFailure(enabled: Boolean) = update { it[Keys.AUTO_RETRY] = enabled }
    suspend fun setCustomDownloadTreeUri(uri: String?) = update {
        if (uri.isNullOrBlank()) it.remove(Keys.CUSTOM_TREE_URI) else it[Keys.CUSTOM_TREE_URI] = uri
    }
    suspend fun configureLock(
        enabled: Boolean,
        type: LockType,
        rawSecret: String?,
        privateFolderOnly: Boolean
    ) = update { prefs ->
        prefs[Keys.APP_LOCK_ENABLED] = enabled && type != LockType.NONE
        prefs[Keys.LOCK_TYPE] = if (enabled) type.id else LockType.NONE.id
        prefs[Keys.LOCK_PRIVATE_ONLY] = privateFolderOnly
        if (!rawSecret.isNullOrBlank()) {
            prefs[Keys.LOCK_SECRET_HASH] = hashSecret(rawSecret)
        } else if (!enabled || type == LockType.NONE) {
            prefs.remove(Keys.LOCK_SECRET_HASH)
        }
    }

    suspend fun setPostScheduleAction(action: PostScheduleAction) =
        update { it[Keys.POST_SCHEDULE_ACTION] = action.id }

    private suspend inline fun update(crossinline block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.appDataStore.edit { block(it) }
    }

    companion object {
        fun hashSecret(secret: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
