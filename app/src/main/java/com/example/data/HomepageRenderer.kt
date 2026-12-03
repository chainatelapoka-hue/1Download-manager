package com.example.data

import android.content.Context
import com.example.model.SearchEngine

class HomepageRenderer(private val context: Context) {

    private val htmlTemplate: String by lazy {
        context.assets.open("homepage.html").bufferedReader().use { it.readText() }
    }

    private val jsTemplate: String by lazy {
        context.assets.open("homepage.js").bufferedReader().use { it.readText() }
    }

    fun render(engine: SearchEngine, isDarkTheme: Boolean): String {
        val configuredJs = jsTemplate
            .replace("{SEARCH_ENGINE_URL}", engine.searchUrlPrefix)
            .replace("{PADDING_TOP}", "0.22")
            .replace("{PADDING_BOTTOM}", "0.78")

        val themeClass = if (isDarkTheme) "dark" else "light"
        val cardBg = if (isDarkTheme) {
            "bg-slate-800/80 border border-slate-700/70 text-slate-100"
        } else {
            "bg-white border border-slate-200/80 text-slate-800 shadow-xs"
        }
        val searchBarBg = if (isDarkTheme) {
            "bg-slate-800/95 border-slate-700 text-slate-100"
        } else {
            "bg-white border-slate-200 text-slate-900"
        }
        val suggestionBg = if (isDarkTheme) {
            "bg-slate-800 border-slate-700 text-slate-100"
        } else {
            "bg-white border-slate-200 text-slate-800"
        }

        return htmlTemplate
            .replace("{THEME_CLASS}", themeClass)
            .replace("{SEARCH_ENGINE_LOGO}", engine.assetLogoPath)
            .replace("{SEARCH_ENGINE_NAME}", engine.displayName)
            .replace("{CARD_BG}", cardBg)
            .replace("{SEARCH_BAR_BG}", searchBarBg)
            .replace("{SUGGESTION_BG}", suggestionBg)
            .replace("{HOMEPAGE_JS}", configuredJs)
    }

    fun loadChangelogHtml(): String {
        return runCatching {
            context.assets.open("changelog.html").bufferedReader().use { it.readText() }
        }.getOrDefault("<html><body><p>Changelog unavailable.</p></body></html>")
    }
}
