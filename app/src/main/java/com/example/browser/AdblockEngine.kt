package com.example.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

object AdblockEngine {

    val DEFAULT_BLOCKED_PATTERNS = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "adnxs.com",
        "criteo.com",
        "taboola.com",
        "outbrain.com",
        "scorecardresearch.com",
        "quantserve.com",
        "amazon-adsystem.com",
        "ads.yahoo.com",
        "ads.twitter.com",
        "pixel.facebook.com",
        "analytics.tiktok.com",
        "popads.net",
        "propellerads.com",
        "adsterra.com",
        "mgid.com",
        "revcontent.com"
    )

    @Volatile
    private var activePatterns: List<String> = DEFAULT_BLOCKED_PATTERNS

    fun updateRules(patterns: List<String>) {
        activePatterns = patterns.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }

    fun shouldBlock(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        val lowerUrl = url.lowercase()

        for (pattern in activePatterns) {
            if (host == pattern || host.endsWith(".$pattern")) return true
            if (pattern.contains("/") && lowerUrl.contains(pattern)) return true
        }
        return false
    }

    fun emptyBlockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    const val COSMETIC_FILTER_JS = """
        (function() {
            if (document.getElementById('__1dm_adblock_css')) return;
            var style = document.createElement('style');
            style.id = '__1dm_adblock_css';
            style.textContent = '[id*="google_ads"], [class*="ad-banner"], [class*="ad-container"], [class*="sponsored-ad"], ins.adsbygoogle { display: none !important; }';
            (document.head || document.documentElement).appendChild(style);
        })();
    """
}
