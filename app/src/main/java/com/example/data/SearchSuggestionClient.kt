package com.example.data

import com.example.model.SearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class SearchSuggestionClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    suspend fun fetchSuggestions(query: String, engine: SearchEngine): List<String> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()

            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val endpoint = when (engine) {
                SearchEngine.DUCKDUCKGO, SearchEngine.STARTPAGE, SearchEngine.BRAVE ->
                    "https://duckduckgo.com/ac/?q=$encoded&type=list"
                else ->
                    "https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded"
            }

            runCatching {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use emptyList()
                    val body = response.body?.string() ?: return@use emptyList()
                    val root = JSONArray(body)
                    if (root.length() < 2) return@use emptyList()
                    val suggestionsArray = root.getJSONArray(1)
                    buildList {
                        val maxCount = minOf(suggestionsArray.length(), 6)
                        for (i in 0 until maxCount) {
                            val item = suggestionsArray.optString(i).trim()
                            if (item.isNotEmpty()) add(item)
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
}
