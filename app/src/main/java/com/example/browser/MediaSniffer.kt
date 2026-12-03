package com.example.browser

import android.net.Uri
import com.example.model.DownloadFormat
import com.example.model.SniffedMedia

object MediaSniffer {

    private val videoExts = setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "m4v")
    private val audioExts = setOf("mp3", "m4a", "aac", "ogg", "flac", "wav", "opus")

    fun inspectUrl(url: String, headers: Map<String, String>? = null): SniffedMedia? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null

        val path = uri.path?.lowercase().orEmpty()
        val ext = path.substringAfterLast('.', "")
        val lowerUrl = url.lowercase()
        val accept = headers?.entries?.firstOrNull { it.key.equals("Accept", true) }?.value?.lowercase().orEmpty()

        return when {
            ext == "m3u8" || lowerUrl.contains(".m3u8?") || accept.contains("application/vnd.apple.mpegurl") -> {
                SniffedMedia(
                    url = url,
                    fileName = deriveFileName(uri, "hls_video.mp4"),
                    mimeType = "application/x-mpegURL",
                    format = DownloadFormat.HLS
                )
            }
            ext == "mpd" || lowerUrl.contains(".mpd?") || accept.contains("application/dash+xml") -> {
                SniffedMedia(
                    url = url,
                    fileName = deriveFileName(uri, "dash_video.mp4"),
                    mimeType = "application/dash+xml",
                    format = DownloadFormat.DASH
                )
            }
            ext == "torrent" -> {
                SniffedMedia(
                    url = url,
                    fileName = deriveFileName(uri, "download.torrent"),
                    mimeType = "application/x-bittorrent",
                    format = DownloadFormat.TORRENT
                )
            }
            ext in videoExts -> {
                SniffedMedia(
                    url = url,
                    fileName = deriveFileName(uri, "video.$ext"),
                    mimeType = "video/$ext",
                    format = DownloadFormat.DIRECT
                )
            }
            ext in audioExts -> {
                SniffedMedia(
                    url = url,
                    fileName = deriveFileName(uri, "audio.$ext"),
                    mimeType = "audio/$ext",
                    format = DownloadFormat.DIRECT
                )
            }
            lowerUrl.contains("mime=video") || lowerUrl.contains("videoplayback") -> {
                SniffedMedia(
                    url = url,
                    fileName = deriveFileName(uri, "stream_video.mp4"),
                    mimeType = "video/mp4",
                    format = DownloadFormat.DIRECT
                )
            }
            lowerUrl.contains("mime=audio") -> {
                SniffedMedia(
                    url = url,
                    fileName = deriveFileName(uri, "stream_audio.m4a"),
                    mimeType = "audio/mp4",
                    format = DownloadFormat.DIRECT
                )
            }
            else -> null
        }
    }

    private fun deriveFileName(uri: Uri, fallback: String): String {
        val last = uri.lastPathSegment?.trim().orEmpty()
        return if (last.contains('.')) {
            if (last.endsWith(".m3u8", true) || last.endsWith(".mpd", true)) {
                last.substringBeforeLast('.') + ".mp4"
            } else {
                last
            }
        } else {
            fallback
        }
    }
}
