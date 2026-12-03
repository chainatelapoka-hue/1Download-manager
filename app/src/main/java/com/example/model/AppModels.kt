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
    val detectedAtMillis: Long = System.currentTimeMillis()
)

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
