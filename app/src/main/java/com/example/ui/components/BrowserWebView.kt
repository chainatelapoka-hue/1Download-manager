package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.AdblockEngine
import com.example.browser.MediaSniffer
import com.example.browser.WebDarkModeInjector
import com.example.data.AppSettings
import com.example.data.HomepageRenderer
import com.example.model.BrowserTab
import com.example.model.SniffedMedia
import com.example.model.ThemeMode
import com.example.model.UserAgentMode
import com.example.ui.WebCommand
import kotlinx.coroutines.flow.SharedFlow

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

private class TabJsBridge(
    private val tabId: String,
    private val onAutoSuggestion: (String, String) -> Unit,
    private val onBannerClick: (String) -> Unit
) {
    @JavascriptInterface
    fun searchAutoSuggestion(query: String) {
        onAutoSuggestion(tabId, query)
    }

    @JavascriptInterface
    fun handleBannerClick(label: String) {
        onBannerClick(label)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MultiTabBrowserWebView(
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    settings: AppSettings,
    homepageRenderer: HomepageRenderer,
    commands: SharedFlow<WebCommand>,
    onPageStarted: (tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    onPageFinished: (tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    onProgressChanged: (tabId: String, progress: Int) -> Unit,
    onAutoSuggestionRequested: (tabId: String, query: String) -> Unit,
    onBannerTileClicked: (String) -> Unit,
    onMediaSniffed: (tabId: String, media: SniffedMedia) -> Unit,
    onAdBlocked: () -> Unit,
    onDownloadRequested: (url: String, fileName: String, mimeType: String) -> Unit,
    onCacheClearedFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDarkStartPage = settings.themeMode != ThemeMode.LIGHT

    val currentSettings = rememberUpdatedState(settings)
    val currentTabs = rememberUpdatedState(tabs)
    val currentOnPageStarted = rememberUpdatedState(onPageStarted)
    val currentOnPageFinished = rememberUpdatedState(onPageFinished)
    val currentOnProgressChanged = rememberUpdatedState(onProgressChanged)
    val currentOnAutoSuggestion = rememberUpdatedState(onAutoSuggestionRequested)
    val currentOnBannerClick = rememberUpdatedState(onBannerTileClicked)
    val currentOnMediaSniffed = rememberUpdatedState(onMediaSniffed)
    val currentOnAdBlocked = rememberUpdatedState(onAdBlocked)
    val currentOnDownloadRequested = rememberUpdatedState(onDownloadRequested)
    val currentIsDarkStart = rememberUpdatedState(isDarkStartPage)

    val container = remember { FrameLayout(context) }
    val webViewPool = remember { mutableMapOf<String, WebView>() }

    fun applyWebViewSettings(webView: WebView, tab: BrowserTab, cfg: AppSettings) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = !tab.isIncognito
            databaseEnabled = !tab.isIncognito
            @Suppress("DEPRECATION")
            saveFormData = !tab.isIncognito
            cacheMode = if (tab.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = when (cfg.userAgentMode) {
                UserAgentMode.MOBILE -> null
                UserAgentMode.DESKTOP -> DESKTOP_USER_AGENT
                UserAgentMode.CUSTOM -> cfg.customUserAgent.takeIf { it.isNotBlank() }
            }
        }
        if (tab.isIncognito) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        }
    }

    fun getOrCreateWebView(tab: BrowserTab): WebView {
        return webViewPool.getOrPut(tab.id) {
            WebView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                applyWebViewSettings(this, tab, currentSettings.value)

                addJavascriptInterface(
                    TabJsBridge(
                        tabId = tab.id,
                        onAutoSuggestion = { id, q -> post { currentOnAutoSuggestion.value(id, q) } },
                        onBannerClick = { label -> post { currentOnBannerClick.value(label) } }
                    ),
                    "JSInterface"
                )

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val reqUrl = request.url?.toString() ?: return null
                        if (!reqUrl.startsWith("http://") && !reqUrl.startsWith("https://")) {
                            return null
                        }
                        val cfg = currentSettings.value
                        if (cfg.adblockEnabled && AdblockEngine.shouldBlock(reqUrl)) {
                            post { currentOnAdBlocked.value() }
                            return AdblockEngine.emptyBlockedResponse()
                        }
                        val sniffed = MediaSniffer.inspectUrl(reqUrl, request.requestHeaders)
                        if (sniffed != null) {
                            post { currentOnMediaSniffed.value(tab.id, sniffed) }
                        }
                        return null
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        val uri = request.url ?: return false
                        val url = uri.toString()
                        val scheme = uri.scheme?.lowercase() ?: return false

                        if (scheme == "magnet" || url.endsWith(".torrent", ignoreCase = true)) {
                            currentOnDownloadRequested.value(url, uri.lastPathSegment ?: "torrent", "application/x-bittorrent")
                            return true
                        }

                        if (scheme == "http" && currentSettings.value.forceHttps) {
                            view.loadUrl("https://" + url.substring(7))
                            return true
                        }

                        return when (scheme) {
                            "http", "https", "file", "about" -> false
                            else -> {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, uri).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                                true
                            }
                        }
                    }

                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        currentOnPageStarted.value(tab.id, url, view.canGoBack(), view.canGoForward())
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        super.onPageFinished(view, url)
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            val cfg = currentSettings.value
                            if (cfg.adblockEnabled) {
                                view.evaluateJavascript(AdblockEngine.COSMETIC_FILTER_JS, null)
                            }
                            if (cfg.webDarkMode) {
                                view.evaluateJavascript(WebDarkModeInjector.ENABLE_DARK_JS, null)
                            } else {
                                view.evaluateJavascript(WebDarkModeInjector.DISABLE_DARK_JS, null)
                            }
                        }
                        currentOnPageFinished.value(tab.id, url, view.title, view.canGoBack(), view.canGoForward())
                    }

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail
                    ): Boolean {
                        val latestTab = currentTabs.value.firstOrNull { it.id == tab.id }
                        if (latestTab == null || latestTab.isHome) {
                            val html = homepageRenderer.render(
                                currentSettings.value.selectedEngine,
                                currentIsDarkStart.value
                            )
                            view.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
                        } else {
                            view.reload()
                        }
                        return true
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView, newProgress: Int) {
                        super.onProgressChanged(view, newProgress)
                        currentOnProgressChanged.value(tab.id, newProgress)
                    }

                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message?
                    ): Boolean {
                        // Block pop-up windows automatically when Ad-blocker is enabled
                        if (currentSettings.value.adblockEnabled && !isUserGesture) {
                            return false
                        }
                        val result = view?.hitTestResult
                        val extra = result?.extra
                        if (!extra.isNullOrBlank() && (extra.startsWith("http://") || extra.startsWith("https://"))) {
                            view.loadUrl(extra)
                        }
                        return false
                    }
                }

                setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                    val guess = android.webkit.URLUtil.guessFileName(url, contentDisposition, mimeType)
                    currentOnDownloadRequested.value(url, guess, mimeType ?: "application/octet-stream")
                }

                // Load initial content for newly created tab
                if (tab.isHome) {
                    val html = homepageRenderer.render(currentSettings.value.selectedEngine, currentIsDarkStart.value)
                    loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
                } else if (tab.url.isNotBlank()) {
                    loadUrl(tab.url)
                }
            }
        }
    }

    // Attach active tab's WebView to container
    LaunchedEffect(activeTab.id) {
        val activeView = getOrCreateWebView(activeTab)
        container.removeAllViews()
        (activeView.parent as? ViewGroup)?.removeView(activeView)
        container.addView(activeView)
    }

    // Apply reactive settings changes to active WebView
    LaunchedEffect(
        activeTab.id,
        settings.userAgentMode,
        settings.customUserAgent,
        settings.webDarkMode,
        settings.adblockEnabled,
        settings.selectedEngine,
        settings.themeMode
    ) {
        val view = getOrCreateWebView(activeTab)
        applyWebViewSettings(view, activeTab, settings)
        if (activeTab.isHome) {
            val html = homepageRenderer.render(settings.selectedEngine, isDarkStartPage)
            view.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
        } else if (activeTab.url.startsWith("http")) {
            view.evaluateJavascript(
                if (settings.webDarkMode) WebDarkModeInjector.ENABLE_DARK_JS else WebDarkModeInjector.DISABLE_DARK_JS,
                null
            )
        }
    }

    // Process ViewModel commands continuously
    LaunchedEffect(commands) {
        commands.collect { cmd ->
            when (cmd) {
                is WebCommand.LoadUrl -> {
                    val tab = currentTabs.value.firstOrNull { it.id == cmd.tabId } ?: activeTab
                    getOrCreateWebView(tab).loadUrl(cmd.url)
                }
                is WebCommand.LoadHome -> {
                    val tab = currentTabs.value.firstOrNull { it.id == cmd.tabId } ?: activeTab
                    val view = getOrCreateWebView(tab)
                    view.clearHistory()
                    val html = homepageRenderer.render(currentSettings.value.selectedEngine, currentIsDarkStart.value)
                    view.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
                }
                is WebCommand.GoBack -> webViewPool[cmd.tabId]?.let { if (it.canGoBack()) it.goBack() }
                is WebCommand.GoForward -> webViewPool[cmd.tabId]?.let { if (it.canGoForward()) it.goForward() }
                is WebCommand.Reload -> webViewPool[cmd.tabId]?.reload()
                is WebCommand.StopLoading -> webViewPool[cmd.tabId]?.stopLoading()
                is WebCommand.ClearCache -> {
                    webViewPool[cmd.tabId]?.clearCache(true)
                    onCacheClearedFeedback()
                }
                is WebCommand.EvaluateJs -> webViewPool[cmd.tabId]?.evaluateJavascript(cmd.script, null)
                is WebCommand.CloseTab -> {
                    webViewPool.remove(cmd.tabId)?.let { wv ->
                        wv.stopLoading()
                        if (cmd.wasIncognito) {
                            wv.clearHistory()
                            wv.clearFormData()
                            wv.clearCache(true)
                        }
                        wv.destroy()
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewPool.values.forEach { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            webViewPool.clear()
        }
    }

    AndroidView(
        factory = { container },
        modifier = modifier
    )
}
