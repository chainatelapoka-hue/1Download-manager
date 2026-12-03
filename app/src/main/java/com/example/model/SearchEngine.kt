package com.example.model

import androidx.annotation.DrawableRes
import com.example.R

enum class SearchEngine(
    val id: String,
    val displayName: String,
    val searchUrlPrefix: String,
    val assetLogoPath: String,
    @DrawableRes val drawableRes: Int,
    val tagline: String
) {
    GOOGLE(
        id = "google",
        displayName = "Google",
        searchUrlPrefix = "https://www.google.com/search?q=",
        assetLogoPath = "logos/google.png",
        drawableRes = R.drawable.engine_google,
        tagline = "Global web search"
    ),
    DUCKDUCKGO(
        id = "duckduckgo",
        displayName = "DuckDuckGo",
        searchUrlPrefix = "https://duckduckgo.com/?q=",
        assetLogoPath = "logos/duckduckgo.png",
        drawableRes = R.drawable.engine_duckduckgo,
        tagline = "Private search"
    ),
    BRAVE(
        id = "brave",
        displayName = "Brave Search",
        searchUrlPrefix = "https://search.brave.com/search?q=",
        assetLogoPath = "logos/brave.png",
        drawableRes = R.drawable.engine_brave,
        tagline = "Independent index"
    ),
    BING(
        id = "bing",
        displayName = "Bing",
        searchUrlPrefix = "https://www.bing.com/search?q=",
        assetLogoPath = "logos/bing.png",
        drawableRes = R.drawable.engine_bing,
        tagline = "Microsoft search"
    ),
    STARTPAGE(
        id = "startpage",
        displayName = "Startpage",
        searchUrlPrefix = "https://www.startpage.com/do/search?q=",
        assetLogoPath = "logos/startpage.png",
        drawableRes = R.drawable.engine_startpage,
        tagline = "Anonymous results"
    ),
    YAHOO(
        id = "yahoo",
        displayName = "Yahoo",
        searchUrlPrefix = "https://search.yahoo.com/search?p=",
        assetLogoPath = "logos/yahoo.png",
        drawableRes = R.drawable.engine_yahoo,
        tagline = "Web & news"
    ),
    YAHOO_JP(
        id = "yahoo_jp",
        displayName = "Yahoo! Japan",
        searchUrlPrefix = "https://search.yahoo.co.jp/search?p=",
        assetLogoPath = "logos/yahoo_jp.png",
        drawableRes = R.drawable.engine_yahoo_jp,
        tagline = "Japan regional"
    ),
    YANDEX(
        id = "yandex",
        displayName = "Yandex",
        searchUrlPrefix = "https://yandex.com/search/?text=",
        assetLogoPath = "logos/yandex.png",
        drawableRes = R.drawable.engine_yandex,
        tagline = "International"
    ),
    YANDEX_RU(
        id = "yandex_ru",
        displayName = "Yandex RU",
        searchUrlPrefix = "https://yandex.ru/search/?text=",
        assetLogoPath = "logos/yandex_ru.png",
        drawableRes = R.drawable.engine_yandex_ru,
        tagline = "Cyrillic & RU"
    ),
    BAIDU(
        id = "baidu",
        displayName = "Baidu",
        searchUrlPrefix = "https://www.baidu.com/s?wd=",
        assetLogoPath = "logos/baidu.png",
        drawableRes = R.drawable.engine_baidu,
        tagline = "Chinese web"
    ),
    ASK(
        id = "ask",
        displayName = "Ask",
        searchUrlPrefix = "https://www.ask.com/web?q=",
        assetLogoPath = "logos/ask.png",
        drawableRes = R.drawable.engine_ask,
        tagline = "Q&A web search"
    ),
    AOL(
        id = "aol",
        displayName = "AOL",
        searchUrlPrefix = "https://search.aol.com/aol/search?q=",
        assetLogoPath = "logos/aol.png",
        drawableRes = R.drawable.engine_aol,
        tagline = "Classic portal"
    ),
    LIGHTNING(
        id = "lightning",
        displayName = "Wikipedia Quick",
        searchUrlPrefix = "https://en.wikipedia.org/w/index.php?search=",
        assetLogoPath = "logos/lightning.png",
        drawableRes = R.drawable.engine_lightning,
        tagline = "Instant encyclopedia"
    );

    companion object {
        fun fromId(id: String?): SearchEngine =
            entries.firstOrNull { it.id == id } ?: GOOGLE
    }
}
