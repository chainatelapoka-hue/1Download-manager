package com.example.model

enum class ThemeMode(val id: String, val label: String) {
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    AMOLED("amoled", "AMOLED Black");

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class UserAgentMode(val id: String, val label: String) {
    MOBILE("mobile", "Mobile"),
    DESKTOP("desktop", "Desktop"),
    CUSTOM("custom", "Custom");

    companion object {
        fun fromId(id: String?): UserAgentMode = entries.firstOrNull { it.id == id } ?: MOBILE
    }
}

enum class DohProvider(val id: String, val label: String, val url: String, val bootstrapIps: List<String>) {
    CLOUDFLARE("cloudflare", "Cloudflare (1.1.1.1)", "https://cloudflare-dns.com/dns-query", listOf("1.1.1.1", "1.0.0.1")),
    GOOGLE("google", "Google (8.8.8.8)", "https://dns.google/dns-query", listOf("8.8.8.8", "8.8.4.4")),
    QUAD9("quad9", "Quad9 (9.9.9.9)", "https://dns.quad9.net/dns-query", listOf("9.9.9.9", "149.112.112.112"));

    companion object {
        fun fromId(id: String?): DohProvider = entries.firstOrNull { it.id == id } ?: CLOUDFLARE
    }
}

enum class DownloadStatus(val id: String) {
    ACTIVE("ACTIVE"),
    QUEUED("QUEUED"),
    PAUSED("PAUSED"),
    COMPLETED("COMPLETED"),
    FAILED("FAILED"),
    SCHEDULED("SCHEDULED");

    companion object {
        fun fromId(id: String?): DownloadStatus = entries.firstOrNull { it.id == id } ?: QUEUED
    }
}

enum class DownloadFormat(val id: String, val label: String) {
    DIRECT("DIRECT", "HTTP"),
    HLS("HLS", "HLS .m3u8"),
    DASH("DASH", "DASH .mpd"),
    TORRENT("TORRENT", "Torrent/Magnet");

    companion object {
        fun fromId(id: String?): DownloadFormat = entries.firstOrNull { it.id == id } ?: DIRECT
    }
}

enum class FileCategory(val id: String, val label: String) {
    ALL("ALL", "All"),
    VIDEOS("VIDEOS", "Videos"),
    MUSIC("MUSIC", "Music"),
    DOCUMENTS("DOCUMENTS", "Documents"),
    ARCHIVES("ARCHIVES", "Archives"),
    APKS("APKS", "APKs"),
    OTHERS("OTHERS", "Others");

    companion object {
        fun fromId(id: String?): FileCategory = entries.firstOrNull { it.id == id } ?: OTHERS

        fun detectFromNameAndMime(fileName: String, mimeType: String?): FileCategory {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val mime = mimeType?.lowercase().orEmpty()
            return when {
                ext in setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "3gp", "ts", "m4v") ||
                    mime.startsWith("video/") -> VIDEOS
                ext in setOf("mp3", "m4a", "aac", "ogg", "flac", "wav", "opus") ||
                    mime.startsWith("audio/") -> MUSIC
                ext in setOf("pdf", "doc", "docx", "txt", "csv", "xls", "xlsx", "ppt", "pptx", "epub") ||
                    mime.startsWith("text/") || mime == "application/pdf" -> DOCUMENTS
                ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2") -> ARCHIVES
                ext == "apk" || mime == "application/vnd.android.package-archive" -> APKS
                else -> OTHERS
            }
        }
    }
}

enum class LockType(val id: String, val label: String) {
    NONE("none", "Disabled"),
    PIN("pin", "PIN"),
    PATTERN("pattern", "Pattern"),
    BIOMETRIC("biometric", "Fingerprint / Biometric");

    companion object {
        fun fromId(id: String?): LockType = entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class PostScheduleAction(val id: String, val label: String) {
    NONE("none", "Keep App Open"),
    WIFI_SETTINGS("wifi", "Prompt Wi-Fi Toggle"),
    CLOSE_APP("close", "Close App After Completion");

    companion object {
        fun fromId(id: String?): PostScheduleAction = entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class BrowserTab(
    val id: String,
    val title: String,
    val url: String,
    val isHome: Boolean,
    val isIncognito: Boolean,
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false
)

data class SniffedMedia(
    val url: String,
    val fileName: String,
    val mimeType: String,
    val format: DownloadFormat,
    val contentLength: Long = -1L,
    val detectedAtMillis: Long = System.currentTimeMillis(),
    val fileInfo: MediaFileInfo? = null
)

/**
 * Details of a captured file, filled in by probing the URL.
 * Any field that could not be determined keeps its default (-1 / 0 / empty).
 */
data class MediaFileInfo(
    val sizeBytes: Long = -1L,
    val mimeType: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = -1L,
    val bitrateBps: Int = 0
) {
    val hasPixels: Boolean get() = width > 0 && height > 0

    /** Quality label based on the shorter side, so portrait video (1080x1920) is still "1080p". */
    val qualityLabel: String?
        get() {
            if (!hasPixels) return null
            val shortSide = minOf(width, height)
            return when {
                shortSide >= 4320 -> "8K"
                shortSide >= 2160 -> "4K"
                shortSide >= 1440 -> "1440p"
                shortSide >= 1080 -> "1080p"
                shortSide >= 720 -> "720p"
                shortSide >= 480 -> "480p"
                shortSide >= 360 -> "360p"
                else -> "${shortSide}p"
            }
        }

    /** Label/value rows to show in the UI. Unknown values are omitted, except size which shows "Unknown". */
    fun detailRows(): List<Pair<String, String>> = buildList {
        add("Size" to formatBytes(sizeBytes))
        qualityLabel?.let { add("Quality" to it) }
        if (hasPixels) add("Pixels" to "$width × $height")
        if (durationMs > 0) add("Duration" to formatDuration(durationMs))
        if (bitrateBps > 0) add("Bitrate" to "${bitrateBps / 1000} kbps")
        if (mimeType.isNotBlank()) add("Type" to mimeType)
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 0L) return "Unknown"
            val units = listOf("B", "KB", "MB", "GB", "TB")
            var value = bytes.toDouble()
            var unit = 0
            while (value >= 1024 && unit < units.lastIndex) {
                value /= 1024
                unit++
            }
            return if (unit == 0) "$bytes B" else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
        }

        fun formatDuration(ms: Long): String {
            val totalSec = ms / 1000
            val h = totalSec / 3600
            val m = (totalSec % 3600) / 60
            val s = totalSec % 60
            return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
            else String.format(java.util.Locale.US, "%d:%02d", m, s)
        }
    }
}

data class StreamVariant(
    val label: String,
    val url: String,
    val bandwidth: Long,
    val resolution: String,
    val format: DownloadFormat
)

data class TorrentFileEntry(
    val index: Int,
    val path: String,
    val length: Long,
    val selected: Boolean = true
)

data class DownloadPartRange(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long
)

data class ChecksumResult(
    val md5: String,
    val sha1: String,
    val sha256: String
)
