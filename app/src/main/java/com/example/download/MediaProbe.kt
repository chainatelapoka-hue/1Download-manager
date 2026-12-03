package com.example.download

import android.media.MediaMetadataRetriever
import com.example.model.MediaFileInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Reads file details for a URL without downloading the whole file.
 *  - Size / MIME come from HEAD, falling back to a 1-byte ranged GET (some servers reject HEAD).
 *  - Pixels / duration / bitrate come from MediaMetadataRetriever, which only fetches the
 *    container header for most MP4/WebM files.
 */
object MediaProbe {

    suspend fun probe(
        url: String,
        client: OkHttpClient,
        headers: Map<String, String>? = null,
        mimeHint: String = ""
    ): MediaFileInfo = withContext(Dispatchers.IO) {
        var size = -1L
        var mime = mimeHint

        runCatching {
            val request = Request.Builder().url(url).head().applyHeaders(headers).build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    size = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    response.header("Content-Type")?.substringBefore(';')?.trim()
                        ?.takeIf { it.isNotBlank() }?.let { mime = it }
                }
            }
        }

        if (size <= 0L) {
            runCatching {
                val request = Request.Builder().url(url)
                    .header("Range", "bytes=0-0")
                    .applyHeaders(headers)
                    .build()
                client.newCall(request).execute().use { response ->
                    // 206 Partial Content: total size is after the slash in Content-Range.
                    response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()?.let { size = it }
                    if (size <= 0L) size = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    if (mime.isBlank()) {
                        response.header("Content-Type")?.substringBefore(';')?.trim()?.let { mime = it }
                    }
                }
            }
        }

        var width = 0
        var height = 0
        var durationMs = -1L
        var bitrate = 0
        if (mime.startsWith("video/") || mime.startsWith("audio/")) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(url, headers.orEmpty())
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (rotation == 90 || rotation == 270) {
                    val tmp = width
                    width = height
                    height = tmp
                }
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            } catch (_: Exception) {
                // Metadata is optional; keep whatever size/MIME we already have.
            } finally {
                runCatching { retriever.release() }
            }
        }

        MediaFileInfo(
            sizeBytes = size,
            mimeType = mime,
            width = width,
            height = height,
            durationMs = durationMs,
            bitrateBps = bitrate
        )
    }

    private fun Request.Builder.applyHeaders(headers: Map<String, String>?): Request.Builder {
        headers?.forEach { (k, v) -> header(k, v) }
        return this
    }
}
