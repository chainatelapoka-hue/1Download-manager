package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Patterns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.browser.AdblockEngine
import com.example.browser.MediaSniffer
import com.example.data.AppPreferencesRepository
import com.example.data.AppSettings
import com.example.data.DomainAppMapper
import com.example.data.DownloadRepository
import com.example.data.HomepageRenderer
import com.example.data.MatchedExternalApp
import com.example.data.SearchSuggestionClient
import com.example.data.db.AdblockRuleEntity
import com.example.data.db.AppDatabase
import com.example.data.db.BookmarkEntity
import com.example.data.db.BrowserTabEntity
import com.example.data.db.DownloadTaskEntity
import com.example.data.db.HistoryEntity
import com.example.download.ChecksumVerifier
import com.example.download.DownloadManagerController
import com.example.download.ParsedTorrentInfo
import com.example.download.StreamManifestParser
import com.example.download.TorrentParser
import com.example.files.ArchiveExtractor
import com.example.model.BrowserTab
import com.example.model.ChecksumResult
import com.example.model.DohProvider
import com.example.model.DownloadFormat
import com.example.model.LockType
import com.example.model.PostScheduleAction
import com.example.model.SearchEngine
import com.example.model.SniffedMedia
import com.example.model.StreamVariant
import com.example.model.ThemeMode
import com.example.model.UserAgentMode
import com.example.network.OkHttpFactory
import com.example.download.MediaProbe
import com.example.model.MediaFileInfo
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.UUID

sealed interface WebCommand {
    data class LoadUrl(val tabId: String, val url: String) : WebCommand
    data class LoadHome(val tabId: String) : WebCommand
    data class GoBack(val tabId: String) : WebCommand
    data class GoForward(val tabId: String) : WebCommand
    data class Reload(val tabId: String) : WebCommand
    data class StopLoading(val tabId: String) : WebCommand
    data class ClearCache(val tabId: String) : WebCommand
    data class EvaluateJs(val tabId: String, val script: String) : WebCommand
    data class CloseTab(val tabId: String, val wasIncognito: Boolean) : WebCommand
}

enum class MainDestination(val label: String) {
    BROWSER("Browser"),
    DOWNLOADS("Downloads"),
    FILES("Files"),
    SETTINGS("Settings")
}

data class NewDownloadDraft(
    val url: String,
    val suggestedName: String,
    val format: DownloadFormat,
    val mimeType: String = "application/octet-stream",
    val variants: List<StreamVariant> = emptyList(),
    val torrentInfo: ParsedTorrentInfo? = null,
    val isLoadingMetadata: Boolean = false,
    val fileInfo: MediaFileInfo? = null,
    val isLoadingFileInfo: Boolean = false
)

private const val PROBE_TIMEOUT_MS = 12_000L

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = AppPreferencesRepository(application)
    private val db = AppDatabase.getInstance(application)
    private val repository = DownloadRepository(db.downloadDao(), db.browserDataDao())
    private val domainAppMapper = DomainAppMapper(application)
    private val suggestionClient = SearchSuggestionClient()
    val homepageRenderer = HomepageRenderer(application)

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    private val _postScheduleEvents = MutableSharedFlow<PostScheduleAction>(extraBufferCapacity = 4)
    val postScheduleEvents: SharedFlow<PostScheduleAction> = _postScheduleEvents.asSharedFlow()

    val downloadController = DownloadManagerController(
        context = application,
        repository = repository,
        onPostScheduleEvent = { action -> _postScheduleEvents.tryEmit(action) }
    )

    val settings: StateFlow<AppSettings> = prefsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    val allDownloads: StateFlow<List<DownloadTaskEntity>> = repository.allDownloads.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val history: StateFlow<List<HistoryEntity>> = repository.history.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val adblockRules: StateFlow<List<AdblockRuleEntity>> = repository.adblockRules.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val speedHistory: StateFlow<List<Long>> = downloadController.speedHistory
    val totalSpeedBytesPerSec: StateFlow<Long> = downloadController.totalSpeedBytesPerSec

    private val initialTab = BrowserTab(
        id = UUID.randomUUID().toString(),
        title = "Start Page",
        url = "",
        isHome = true,
        isIncognito = false
    )

    private val _tabs = MutableStateFlow(listOf(initialTab))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(initialTab.id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _addressInput = MutableStateFlow("")
    val addressInput: StateFlow<String> = _addressInput.asStateFlow()

    private val _destination = MutableStateFlow(MainDestination.BROWSER)
    val destination: StateFlow<MainDestination> = _destination.asStateFlow()

    private val _sniffedMediaByTab = MutableStateFlow<Map<String, List<SniffedMedia>>>(emptyMap())
    val sniffedMediaByTab: StateFlow<Map<String, List<SniffedMedia>>> = _sniffedMediaByTab.asStateFlow()

    private val _blockedAdsCount = MutableStateFlow(0)
    val blockedAdsCount: StateFlow<Int> = _blockedAdsCount.asStateFlow()

    private val _matchedApp = MutableStateFlow<MatchedExternalApp?>(null)
    val matchedApp: StateFlow<MatchedExternalApp?> = _matchedApp.asStateFlow()

    private val _newDownloadDraft = MutableStateFlow<NewDownloadDraft?>(null)
    val newDownloadDraft: StateFlow<NewDownloadDraft?> = _newDownloadDraft.asStateFlow()

    private val _isAppUnlocked = MutableStateFlow(false)
    val isAppUnlocked: StateFlow<Boolean> = _isAppUnlocked.asStateFlow()

    private val _isPrivateVaultUnlocked = MutableStateFlow(false)
    val isPrivateVaultUnlocked: StateFlow<Boolean> = _isPrivateVaultUnlocked.asStateFlow()

    private val _webCommands = MutableSharedFlow<WebCommand>(extraBufferCapacity = 32)
    val webCommands: SharedFlow<WebCommand> = _webCommands.asSharedFlow()

    private var suggestionJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureSeededAdblockRules(AdblockEngine.DEFAULT_BLOCKED_PATTERNS)
            val savedTabs = repository.getSavedTabs()
            if (savedTabs.isNotEmpty()) {
                val restored = savedTabs.map { entity ->
                    BrowserTab(
                        id = entity.id,
                        title = entity.title,
                        url = entity.url,
                        isHome = entity.isHome,
                        isIncognito = false
                    )
                }
                _tabs.value = restored
                _activeTabId.value = restored.first().id
                _addressInput.value = restored.first().url
            }
        }

        viewModelScope.launch {
            settings.collect { current ->
                downloadController.updateSettings(current)
                if (!current.appLockEnabled || current.lockPrivateFolderOnly) {
                    _isAppUnlocked.value = true
                }
                if (!current.appLockEnabled) {
                    _isPrivateVaultUnlocked.value = true
                }
            }
        }

        viewModelScope.launch {
            adblockRules.collect { rules ->
                AdblockEngine.updateRules(rules.filter { it.isEnabled }.map { it.pattern })
            }
        }
    }

    fun selectDestination(dest: MainDestination) {
        _destination.value = dest
    }

    fun unlockApp() {
        _isAppUnlocked.value = true
    }

    fun unlockPrivateVault() {
        _isPrivateVaultUnlocked.value = true
    }

    fun lockPrivateVault() {
        _isPrivateVaultUnlocked.value = false
    }

    fun activeTab(): BrowserTab =
        _tabs.value.firstOrNull { it.id == _activeTabId.value } ?: _tabs.value.first()

    fun onAddressInputChanged(input: String) {
        _addressInput.value = input
    }

    fun submitAddressOrSearch(rawInput: String) {
        val normalized = normalizeInputToUrl(rawInput, settings.value.selectedEngine, settings.value.forceHttps)
            ?: return
        openUrlInActiveTab(normalized)
    }

    fun openUrlInActiveTab(rawUrl: String) {
        val url = enforceHttpsIfEnabled(rawUrl)
        if (url.startsWith("magnet:?", ignoreCase = true) || url.endsWith(".torrent", ignoreCase = true)) {
            prepareDownloadDialog(url)
            return
        }
        val tabId = _activeTabId.value
        updateTab(tabId) { it.copy(url = url, isHome = false, isLoading = true, progress = 10) }
        _addressInput.value = url
        _matchedApp.value = if (settings.value.detectExternalApps) {
            domainAppMapper.findInstalledAppForUrl(url)
        } else null
        _destination.value = MainDestination.BROWSER
        _webCommands.tryEmit(WebCommand.LoadUrl(tabId, url))
    }

    fun openNewTab(isIncognito: Boolean, initialUrl: String? = null) {
        val newTab = BrowserTab(
            id = UUID.randomUUID().toString(),
            title = if (isIncognito) "Private Tab" else "Start Page",
            url = initialUrl.orEmpty(),
            isHome = initialUrl.isNullOrBlank(),
            isIncognito = isIncognito
        )
        _tabs.update { it + newTab }
        _activeTabId.value = newTab.id
        _addressInput.value = newTab.url
        _matchedApp.value = null
        persistTabIfNormal(newTab)
        if (!initialUrl.isNullOrBlank()) {
            _webCommands.tryEmit(WebCommand.LoadUrl(newTab.id, enforceHttpsIfEnabled(initialUrl)))
        } else {
            _webCommands.tryEmit(WebCommand.LoadHome(newTab.id))
        }
    }

    fun switchTab(tabId: String) {
        val target = _tabs.value.firstOrNull { it.id == tabId } ?: return
        _activeTabId.value = target.id
        _addressInput.value = target.url
        _matchedApp.value = if (!target.isHome && settings.value.detectExternalApps) {
            domainAppMapper.findInstalledAppForUrl(target.url)
        } else null
    }

    fun closeTab(tabId: String) {
        val current = _tabs.value
        val target = current.firstOrNull { it.id == tabId } ?: return
        if (current.size == 1) {
            val reset = target.copy(title = "Start Page", url = "", isHome = true, progress = 0, isLoading = false, canGoBack = false, canGoForward = false)
            _tabs.value = listOf(reset)
            _addressInput.value = ""
            _matchedApp.value = null
            _sniffedMediaByTab.update { it - tabId }
            _webCommands.tryEmit(WebCommand.LoadHome(tabId))
            return
        }

        val remaining = current.filterNot { it.id == tabId }
        _tabs.value = remaining
        _sniffedMediaByTab.update { it - tabId }
        viewModelScope.launch { repository.deleteSavedTab(tabId) }
        _webCommands.tryEmit(WebCommand.CloseTab(tabId, target.isIncognito))

        if (_activeTabId.value == tabId) {
            val next = remaining.last()
            _activeTabId.value = next.id
            _addressInput.value = next.url
        }
    }

    fun goHome() {
        val tabId = _activeTabId.value
        updateTab(tabId) {
            it.copy(
                title = if (it.isIncognito) "Private Tab" else "Start Page",
                url = "",
                isHome = true,
                isLoading = false,
                progress = 0
            )
        }
        _addressInput.value = ""
        _matchedApp.value = null
        _sniffedMediaByTab.update { it - tabId }
        _webCommands.tryEmit(WebCommand.LoadHome(tabId))
    }

    fun goBack(): Boolean {
        val tab = activeTab()
        return when {
            tab.canGoBack -> {
                _webCommands.tryEmit(WebCommand.GoBack(tab.id))
                true
            }
            !tab.isHome -> {
                goHome()
                true
            }
            else -> false
        }
    }

    fun goForward() {
        val tab = activeTab()
        if (tab.canGoForward) _webCommands.tryEmit(WebCommand.GoForward(tab.id))
    }

    fun reloadOrStop() {
        val tab = activeTab()
        when {
            tab.isHome -> _webCommands.tryEmit(WebCommand.LoadHome(tab.id))
            tab.isLoading -> _webCommands.tryEmit(WebCommand.StopLoading(tab.id))
            else -> _webCommands.tryEmit(WebCommand.Reload(tab.id))
        }
    }

    fun onWebPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        if (url == "about:blank" || url.startsWith("file:///android_asset/")) return
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        updateTab(tabId) {
            it.copy(
                isHome = false,
                url = url,
                isLoading = true,
                progress = 12,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        if (tabId == _activeTabId.value) {
            _addressInput.value = url
            _matchedApp.value = if (settings.value.detectExternalApps) {
                domainAppMapper.findInstalledAppForUrl(url)
            } else null
        }
        // Reset sniffed media list when navigating to a new top-level page
        if (tab != null && tab.url != url) {
            _sniffedMediaByTab.update { it - tabId }
        }
    }

    fun onWebPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        if (url == "about:blank" || url.startsWith("file:///android_asset/")) {
            updateTab(tabId) { it.copy(isLoading = false, progress = 100, canGoBack = canGoBack, canGoForward = canGoForward) }
            return
        }
        val cleanTitle = title?.takeIf { it.isNotBlank() } ?: url
        updateTab(tabId) {
            val updated = it.copy(
                isHome = false,
                url = url,
                title = cleanTitle,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
            persistTabIfNormal(updated)
            updated
        }
        if (tabId == _activeTabId.value) {
            _addressInput.value = url
        }
        val isIncognito = _tabs.value.firstOrNull { it.id == tabId }?.isIncognito == true
        if (!isIncognito) {
            viewModelScope.launch { repository.recordHistory(cleanTitle, url) }
        }
    }

    fun onWebProgressChanged(tabId: String, progress: Int) {
        updateTab(tabId) {
            it.copy(
                progress = progress.coerceIn(0, 100),
                isLoading = progress in 1..99 && !it.isHome
            )
        }
    }

    fun onMediaSniffed(tabId: String, media: SniffedMedia) {
        var isNew = false
        _sniffedMediaByTab.update { map ->
            val currentList = map[tabId].orEmpty()
            if (currentList.any { it.url == media.url }) map
            else {
                isNew = true
                map + (tabId to (listOf(media) + currentList).take(30))
            }
        }
        if (isNew) probeSniffedMedia(tabId, media.url, media.mimeType)
    }

    fun onAdBlocked() {
        _blockedAdsCount.update { it + 1 }
    }

    fun onSearchAutoSuggestionRequested(tabId: String, query: String) {
        suggestionJob?.cancel()
        suggestionJob = viewModelScope.launch {
            delay(180)
            val results = suggestionClient.fetchSuggestions(query, settings.value.selectedEngine)
            val escapedJson = JSONObject.quote(JSONArray(results).toString())
            _webCommands.tryEmit(WebCommand.EvaluateJs(tabId, "autoSuggestionResult($escapedJson);"))
        }
    }

    fun onBannerTileClicked(label: String) {
        when (label.lowercase()) {
            "youtube" -> openUrlInActiveTab("https://m.youtube.com")
            "reddit" -> openUrlInActiveTab("https://www.reddit.com")
            "x" -> openUrlInActiveTab("https://twitter.com")
            "wikipedia" -> openUrlInActiveTab("https://en.m.wikipedia.org")
            "github" -> openUrlInActiveTab("https://github.com")
            "telegram" -> openUrlInActiveTab("https://t.me/s/telegram")
            "facebook" -> openUrlInActiveTab("https://m.facebook.com")
            "downloads" -> selectDestination(MainDestination.DOWNLOADS)
        }
    }

    fun prepareDownloadDialog(rawUrl: String, suggestedName: String = "", mimeType: String = "application/octet-stream") {
        val url = rawUrl.trim()
        if (url.isEmpty()) return

        val sniffed = MediaSniffer.inspectUrl(url)
        val format = when {
            url.startsWith("magnet:?", ignoreCase = true) || url.endsWith(".torrent", true) -> DownloadFormat.TORRENT
            sniffed != null -> sniffed.format
            else -> DownloadFormat.DIRECT
        }
        val initialName = suggestedName.ifBlank {
            sniffed?.fileName ?: url.substringBefore('?').substringAfterLast('/').ifBlank { "download" }
        }

        if (format == DownloadFormat.HLS || format == DownloadFormat.DASH) {
            _newDownloadDraft.value = NewDownloadDraft(
                url = url,
                suggestedName = initialName,
                format = format,
                mimeType = mimeType,
                isLoadingMetadata = true
            )
            viewModelScope.launch {
                val client = OkHttpFactory.createClient(settings.value.dohEnabled, settings.value.dohProvider)
                val parsed = StreamManifestParser.parseManifest(url, format, client)
                _newDownloadDraft.update { draft ->
                    draft?.copy(variants = parsed.variants, isLoadingMetadata = false)
                }
            }
        } else if (url.startsWith("magnet:?", ignoreCase = true)) {
            val torrentInfo = TorrentParser.parseMagnetUri(url)
            _newDownloadDraft.value = NewDownloadDraft(
                url = url,
                suggestedName = torrentInfo?.name ?: initialName,
                format = DownloadFormat.TORRENT,
                mimeType = "application/x-bittorrent",
                torrentInfo = torrentInfo
            )
        } else {
            _newDownloadDraft.value = NewDownloadDraft(
                url = url,
                suggestedName = initialName,
                format = format,
                mimeType = mimeType,
                isLoadingFileInfo = true
            )
            viewModelScope.launch {
                val info = probeFileInfo(url, mimeType)
                _newDownloadDraft.update { draft ->
                    if (draft?.url == url) draft.copy(fileInfo = info, isLoadingFileInfo = false) else draft
                }
            }
        }
    }

    /** Probes size, MIME and resolution for a URL. Returns null if the probe times out. */
    private suspend fun probeFileInfo(url: String, mimeHint: String = ""): MediaFileInfo? {
        val client = OkHttpFactory.createClient(settings.value.dohEnabled, settings.value.dohProvider)
        return withTimeoutOrNull(PROBE_TIMEOUT_MS) { MediaProbe.probe(url, client, mimeHint = mimeHint) }
            ?: MediaFileInfo()
    }

    private fun probeSniffedMedia(tabId: String, url: String, mimeHint: String) {
        viewModelScope.launch {
            val info = probeFileInfo(url, mimeHint)
            _sniffedMediaByTab.update { map ->
                val list = map[tabId] ?: return@update map
                map + (tabId to list.map { if (it.url == url) it.copy(fileInfo = info) else it })
            }
        }
    }

    fun prepareTorrentFileFromUri(uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            val parsed = bytes?.let { TorrentParser.parseTorrentBytes(it) }
            if (parsed == null) {
                _uiMessages.tryEmit("Invalid or corrupted .torrent file")
                return@launch
            }
            _newDownloadDraft.value = NewDownloadDraft(
                url = "magnet:?xt=urn:btih:${parsed.infoHashHex}&dn=${URLEncoder.encode(parsed.name, "UTF-8")}",
                suggestedName = parsed.name,
                format = DownloadFormat.TORRENT,
                mimeType = "application/x-bittorrent",
                torrentInfo = parsed
            )
        }
    }

    fun dismissDownloadDialog() {
        _newDownloadDraft.value = null
    }

    fun startDownloadFromDraft(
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
    ) {
        val scheduledAt = scheduleDelayMinutes?.takeIf { it > 0 }?.let {
            System.currentTimeMillis() + it * 60_000L
        }
        val metaJson = JSONObject().apply {
            if (selectedVariant != null) {
                put("selectedVariantUrl", selectedVariant.url)
                put("resolution", selectedVariant.resolution)
            }
            _newDownloadDraft.value?.torrentInfo?.let { info ->
                put("infoHashHex", info.infoHashHex)
                put("trackers", JSONArray(info.trackers))
                put("selectedFiles", JSONArray(selectedTorrentFiles))
            }
        }.toString()

        viewModelScope.launch {
            downloadController.enqueueDownload(
                url = url,
                fileName = fileName,
                format = format,
                threadCount = threadCount,
                speedLimitKbps = speedLimitKbps,
                streamMetadataJson = metaJson,
                scheduledAtMillis = scheduledAt,
                isLocked = isLocked,
                sequentialDownload = sequentialTorrent
            )
            _newDownloadDraft.value = null
            _uiMessages.tryEmit(
                if (scheduledAt != null) "Scheduled: $fileName" else "Download queued: $fileName"
            )
        }
    }

    fun importLinksFromText(rawText: String) {
        val urls = rawText.lines()
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("magnet:?") }
        if (urls.isEmpty()) {
            _uiMessages.tryEmit("No valid HTTP/HTTPS or Magnet links found")
            return
        }
        viewModelScope.launch {
            urls.forEach { link ->
                val format = if (link.startsWith("magnet:?")) DownloadFormat.TORRENT else {
                    MediaSniffer.inspectUrl(link)?.format ?: DownloadFormat.DIRECT
                }
                downloadController.enqueueDownload(
                    url = link,
                    fileName = link.substringBefore('?').substringAfterLast('/').ifBlank { "imported_item" },
                    format = format
                )
            }
            _uiMessages.tryEmit("Imported ${urls.size} download link(s)")
        }
    }

    fun exportAllLinksText(): String =
        allDownloads.value.joinToString("\n") { it.activeUrl }

    fun toggleCurrentBookmark() {
        val tab = activeTab()
        if (tab.isHome || tab.url.isBlank()) return
        viewModelScope.launch {
            val existing = bookmarks.value.firstOrNull { it.url == tab.url }
            if (existing != null) {
                repository.deleteBookmark(existing.id)
                _uiMessages.tryEmit("Bookmark removed")
            } else {
                repository.addBookmark(tab.title, tab.url)
                _uiMessages.tryEmit("Bookmark saved")
            }
        }
    }

    fun deleteBookmark(id: Long) = viewModelScope.launch { repository.deleteBookmark(id) }
    fun clearHistory() = viewModelScope.launch { repository.clearHistory(); _uiMessages.tryEmit("History cleared") }
    fun deleteHistoryItem(id: Long) = viewModelScope.launch { repository.deleteHistoryItem(id) }

    fun addAdblockRule(pattern: String) = viewModelScope.launch { repository.addAdblockRule(pattern) }
    fun setAdblockRuleEnabled(id: Long, enabled: Boolean) = viewModelScope.launch { repository.setAdblockRuleEnabled(id, enabled) }
    fun deleteCustomAdblockRule(id: Long) = viewModelScope.launch { repository.deleteCustomAdblockRule(id) }

    fun toggleDownloadLock(task: DownloadTaskEntity) {
        viewModelScope.launch {
            repository.setDownloadLocked(task.id, !task.isLocked)
        }
    }

    suspend fun verifyFileChecksums(task: DownloadTaskEntity): ChecksumResult? {
        val file = File(task.localFilePath)
        val result = ChecksumVerifier.computeFromFile(file) ?: return null
        repository.updateChecksums(task.id, result.md5, result.sha1, result.sha256)
        return result
    }

    fun extractArchiveTask(task: DownloadTaskEntity) {
        viewModelScope.launch {
            val result = ArchiveExtractor.extractArchive(File(task.localFilePath))
            _uiMessages.tryEmit(result.message)
        }
    }

    fun openMatchedExternalApp(): Boolean {
        val match = _matchedApp.value ?: return false
        return domainAppMapper.launchInApp(match)
    }

    fun dismissMatchedApp() {
        _matchedApp.value = null
    }

    fun clearWebCache() {
        _webCommands.tryEmit(WebCommand.ClearCache(_activeTabId.value))
    }

    fun handleIncomingIntentUri(uri: Uri?) {
        val raw = uri?.toString()?.trim().orEmpty()
        if (raw.startsWith("magnet:?", ignoreCase = true)) {
            _destination.value = MainDestination.DOWNLOADS
            prepareDownloadDialog(raw)
        } else if (raw.startsWith("http://") || raw.startsWith("https://")) {
            openUrlInActiveTab(raw)
        }
    }

    // Settings updates
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setSearchEngine(engine: SearchEngine) = viewModelScope.launch {
        prefsRepo.setSearchEngine(engine)
        if (activeTab().isHome) _webCommands.tryEmit(WebCommand.LoadHome(_activeTabId.value))
    }
    fun setDetectExternalApps(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setDetectExternalApps(enabled)
        if (!enabled) _matchedApp.value = null
    }
    fun setUserAgentMode(mode: UserAgentMode) = viewModelScope.launch {
        prefsRepo.setUserAgentMode(mode)
        if (!activeTab().isHome) _webCommands.tryEmit(WebCommand.Reload(_activeTabId.value))
    }
    fun setCustomUserAgent(ua: String) = viewModelScope.launch { prefsRepo.setCustomUserAgent(ua) }
    fun setForceHttps(enabled: Boolean) = viewModelScope.launch { prefsRepo.setForceHttps(enabled) }
    fun setDohEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDohEnabled(enabled) }
    fun setDohProvider(provider: DohProvider) = viewModelScope.launch { prefsRepo.setDohProvider(provider) }
    fun setAdblockEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAdblockEnabled(enabled) }
    fun setWebDarkMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.setWebDarkMode(enabled) }
    fun setClipboardMonitor(enabled: Boolean) = viewModelScope.launch { prefsRepo.setClipboardMonitor(enabled) }
    fun setMaxConcurrentDownloads(count: Int) = viewModelScope.launch { prefsRepo.setMaxConcurrentDownloads(count) }
    fun setDefaultThreadCount(count: Int) = viewModelScope.launch { prefsRepo.setDefaultThreadCount(count) }
    fun setGlobalSpeedLimitKbps(kbps: Int) = viewModelScope.launch { prefsRepo.setGlobalSpeedLimitKbps(kbps) }
    fun setAutoRetryOnFailure(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoRetryOnFailure(enabled) }
    fun setCustomDownloadTreeUri(uri: String?) = viewModelScope.launch { prefsRepo.setCustomDownloadTreeUri(uri) }
    fun setPostScheduleAction(action: PostScheduleAction) = viewModelScope.launch { prefsRepo.setPostScheduleAction(action) }
    fun configureLock(enabled: Boolean, type: LockType, rawSecret: String?, privateOnly: Boolean) =
        viewModelScope.launch {
            prefsRepo.configureLock(enabled, type, rawSecret, privateOnly)
            _isAppUnlocked.value = true
            _isPrivateVaultUnlocked.value = true
        }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.update { list -> list.map { if (it.id == tabId) transform(it) else it } }
    }

    private fun persistTabIfNormal(tab: BrowserTab) {
        if (tab.isIncognito) return
        val order = _tabs.value.indexOfFirst { it.id == tab.id }.coerceAtLeast(0)
        viewModelScope.launch {
            repository.saveTab(
                BrowserTabEntity(
                    id = tab.id,
                    title = tab.title,
                    url = tab.url,
                    isHome = tab.isHome,
                    sortOrder = order
                )
            )
        }
    }

    private fun enforceHttpsIfEnabled(url: String): String {
        return if (settings.value.forceHttps && url.startsWith("http://", ignoreCase = true)) {
            "https://" + url.substring(7)
        } else {
            url
        }
    }

    companion object {
        fun normalizeInputToUrl(rawInput: String, engine: SearchEngine, forceHttps: Boolean): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("magnet:?", ignoreCase = true)) return trimmed
            if (trimmed.startsWith("https://", ignoreCase = true)) return trimmed
            if (trimmed.startsWith("http://", ignoreCase = true)) {
                return if (forceHttps) "https://" + trimmed.substring(7) else trimmed
            }
            if (!trimmed.contains(" ") && Patterns.WEB_URL.matcher(trimmed).matches()) {
                return "https://$trimmed"
            }
            return engine.searchUrlPrefix + URLEncoder.encode(trimmed, "UTF-8")
        }
    }
}
