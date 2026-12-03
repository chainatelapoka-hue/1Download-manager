package com.example.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Xml
import com.example.model.DownloadFormat
import com.example.model.StreamVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.net.URI
import java.nio.ByteBuffer

data class ParsedPlaylist(
    val variants: List<StreamVariant>,
    val initSegmentUrl: String? = null,
    val segmentUrls: List<String> = emptyList()
)

object StreamManifestParser {

    suspend fun parseManifest(
        url: String,
        format: DownloadFormat,
        client: OkHttpClient
    ): ParsedPlaylist = withContext(Dispatchers.IO) {
        val text = fetchText(url, client) ?: return@withContext ParsedPlaylist(
            variants = listOf(StreamVariant("Default Stream", url, 0L, "Auto", format))
        )
        when (format) {
            DownloadFormat.HLS -> parseHls(url, text)
            DownloadFormat.DASH -> parseDash(url, text)
            else -> ParsedPlaylist(emptyList())
        }
    }

    suspend fun resolveSegments(
        variantUrl: String,
        format: DownloadFormat,
        client: OkHttpClient
    ): Pair<String?, List<String>> = withContext(Dispatchers.IO) {
        val text = fetchText(variantUrl, client) ?: return@withContext null to emptyList()
        val parsed = when (format) {
            DownloadFormat.HLS -> parseHls(variantUrl, text)
            DownloadFormat.DASH -> parseDash(variantUrl, text)
            else -> ParsedPlaylist(emptyList())
        }
        if (parsed.segmentUrls.isNotEmpty()) {
            parsed.initSegmentUrl to parsed.segmentUrls
        } else if (parsed.variants.isNotEmpty() && parsed.variants.first().url != variantUrl) {
            val childText = fetchText(parsed.variants.first().url, client) ?: return@withContext null to emptyList()
            val childParsed = when (format) {
                DownloadFormat.HLS -> parseHls(parsed.variants.first().url, childText)
                DownloadFormat.DASH -> parseDash(parsed.variants.first().url, childText)
                else -> ParsedPlaylist(emptyList())
            }
            childParsed.initSegmentUrl to childParsed.segmentUrls
        } else {
            null to emptyList()
        }
    }

    private fun fetchText(url: String, client: OkHttpClient): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun parseHls(baseUrl: String, m3u8: String): ParsedPlaylist {
        val lines = m3u8.lines().map { it.trim() }
        val variants = mutableListOf<StreamVariant>()
        val segments = mutableListOf<String>()
        var initUrl: String? = null

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-MAP:", ignoreCase = true)) {
                val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                if (!uri.isNullOrBlank()) {
                    initUrl = resolveUrl(baseUrl, uri)
                }
            } else if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val bandwidth = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val res = Regex("RESOLUTION=(\\d+x\\d+)").find(line)?.groupValues?.getOrNull(1) ?: "Auto"
                val nextLine = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                if (!nextLine.isNullOrBlank()) {
                    val label = if (res != "Auto") "$res (${bandwidth / 1000} kbps)" else "${bandwidth / 1000} kbps"
                    variants += StreamVariant(
                        label = label,
                        url = resolveUrl(baseUrl, nextLine),
                        bandwidth = bandwidth,
                        resolution = res,
                        format = DownloadFormat.HLS
                    )
                }
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                if (variants.isEmpty()) {
                    segments += resolveUrl(baseUrl, line)
                }
            }
            i++
        }

        val sortedVariants = variants.sortedByDescending { it.bandwidth }.ifEmpty {
            listOf(StreamVariant("Default HLS", baseUrl, 0L, "Auto", DownloadFormat.HLS))
        }
        return ParsedPlaylist(
            variants = sortedVariants,
            initSegmentUrl = initUrl,
            segmentUrls = segments
        )
    }

    private fun parseDash(baseUrl: String, mpdXml: String): ParsedPlaylist {
        val variants = mutableListOf<StreamVariant>()
        val segments = mutableListOf<String>()
        var initUrl: String? = null

        runCatching {
            val parser = Xml.newPullParser()
            parser.setInput(StringReader(mpdXml))
            var currentAdaptationMime = ""
            var currentRepId = ""
            var currentBandwidth = 0L
            var currentWidth = ""
            var currentHeight = ""
            var templateMedia = ""
            var templateInit = ""
            var startNumber = 1
            var inBaseUrl = false

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name) {
                            "AdaptationSet" -> {
                                currentAdaptationMime = parser.getAttributeValue(null, "mimeType").orEmpty()
                            }
                            "Representation" -> {
                                currentRepId = parser.getAttributeValue(null, "id").orEmpty()
                                currentBandwidth = parser.getAttributeValue(null, "bandwidth")?.toLongOrNull() ?: 0L
                                currentWidth = parser.getAttributeValue(null, "width").orEmpty()
                                currentHeight = parser.getAttributeValue(null, "height").orEmpty()
                            }
                            "SegmentTemplate" -> {
                                val media = parser.getAttributeValue(null, "media").orEmpty()
                                val init = parser.getAttributeValue(null, "initialization").orEmpty()
                                startNumber = parser.getAttributeValue(null, "startNumber")?.toIntOrNull() ?: 1
                                if (media.isNotBlank()) templateMedia = media
                                if (init.isNotBlank()) templateInit = init
                            }
                            "SegmentURL" -> {
                                val media = parser.getAttributeValue(null, "media")
                                if (!media.isNullOrBlank()) {
                                    segments += resolveUrl(baseUrl, media)
                                }
                            }
                            "Initialization" -> {
                                val src = parser.getAttributeValue(null, "sourceURL")
                                if (!src.isNullOrBlank() && initUrl == null) {
                                    initUrl = resolveUrl(baseUrl, src)
                                }
                            }
                            "BaseURL" -> inBaseUrl = true
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inBaseUrl) {
                            val text = parser.text.trim()
                            if (text.isNotEmpty()) {
                                val resolved = resolveUrl(baseUrl, text)
                                val res = if (currentWidth.isNotEmpty() && currentHeight.isNotEmpty()) {
                                    "${currentWidth}x$currentHeight"
                                } else currentAdaptationMime.ifEmpty { "Stream" }
                                variants += StreamVariant(
                                    label = "$res (${currentBandwidth / 1000} kbps)",
                                    url = resolved,
                                    bandwidth = currentBandwidth,
                                    resolution = res,
                                    format = DownloadFormat.DASH
                                )
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "BaseURL") inBaseUrl = false
                        if (parser.name == "Representation" && templateMedia.isNotBlank()) {
                            val res = if (currentWidth.isNotEmpty() && currentHeight.isNotEmpty()) {
                                "${currentWidth}x$currentHeight"
                            } else "DASH"
                            if (initUrl == null && templateInit.isNotBlank()) {
                                initUrl = resolveUrl(
                                    baseUrl,
                                    templateInit
                                        .replace("\$RepresentationID\$", currentRepId)
                                        .replace("\$Bandwidth\$", currentBandwidth.toString())
                                )
                            }
                            if (variants.none { it.bandwidth == currentBandwidth && it.resolution == res }) {
                                variants += StreamVariant(
                                    label = "$res (${currentBandwidth / 1000} kbps)",
                                    url = baseUrl,
                                    bandwidth = currentBandwidth,
                                    resolution = res,
                                    format = DownloadFormat.DASH
                                )
                            }
                            if (segments.isEmpty()) {
                                for (num in startNumber until startNumber + 12) {
                                    val seg = templateMedia
                                        .replace("\$RepresentationID\$", currentRepId)
                                        .replace("\$Bandwidth\$", currentBandwidth.toString())
                                        .replace("\$Number\$", num.toString())
                                    segments += resolveUrl(baseUrl, seg)
                                }
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }

        val sortedVariants = variants.sortedByDescending { it.bandwidth }.ifEmpty {
            listOf(StreamVariant("Default DASH", baseUrl, 0L, "Auto", DownloadFormat.DASH))
        }
        return ParsedPlaylist(
            variants = sortedVariants,
            initSegmentUrl = initUrl,
            segmentUrls = segments
        )
    }

    fun mergeSegmentsToMp4(segmentFiles: List<File>, outputMp4: File): Boolean {
        if (segmentFiles.isEmpty()) return false
        outputMp4.parentFile?.mkdirs()

        // First attempt native MediaExtractor + MediaMuxer remuxing into a single MP4 container.
        val muxed = runCatching {
            val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val firstExtractor = MediaExtractor()
                firstExtractor.setDataSource(segmentFiles.first().absolutePath)
                val trackIndexMap = mutableMapOf<Int, Int>()
                var maxSampleSize = 256 * 1024

                for (i in 0 until firstExtractor.trackCount) {
                    val format = firstExtractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        val outIdx = muxer.addTrack(format)
                        trackIndexMap[i] = outIdx
                        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                            maxSampleSize = maxOf(maxSampleSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                        }
                    }
                }
                firstExtractor.release()
                if (trackIndexMap.isEmpty()) return@runCatching false

                muxer.start()
                val buffer = ByteBuffer.allocate(maxSampleSize)
                val bufferInfo = MediaCodec.BufferInfo()
                var ptsOffsetUs = 0L

                for (seg in segmentFiles) {
                    if (!seg.exists() || seg.length() == 0L) continue
                    val extractor = MediaExtractor()
                    extractor.setDataSource(seg.absolutePath)
                    for (inIdx in trackIndexMap.keys) {
                        if (inIdx < extractor.trackCount) extractor.selectTrack(inIdx)
                    }
                    var segMaxPts = 0L
                    while (true) {
                        val trackIdx = extractor.sampleTrackIndex
                        if (trackIdx < 0) break
                        val outTrackIdx = trackIndexMap[trackIdx]
                        if (outTrackIdx == null) {
                            extractor.advance()
                            continue
                        }
                        buffer.clear()
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break
                        val sampleTime = extractor.sampleTime
                        segMaxPts = maxOf(segMaxPts, sampleTime)
                        bufferInfo.set(0, sampleSize, ptsOffsetUs + sampleTime, extractor.sampleFlags)
                        muxer.writeSampleData(outTrackIdx, buffer, bufferInfo)
                        extractor.advance()
                    }
                    ptsOffsetUs += segMaxPts + 33_333L
                    extractor.release()
                }
                muxer.stop()
                true
            } finally {
                runCatching { muxer.release() }
            }
        }.getOrDefault(false)

        if (muxed && outputMp4.exists() && outputMp4.length() > 0L) return true

        // Fallback: direct byte-stream concatenation (works cleanly for fMP4 init+m4s and MPEG-TS streams)
        return runCatching {
            FileOutputStream(outputMp4).use { out ->
                val buf = ByteArray(32 * 1024)
                for (seg in segmentFiles) {
                    if (!seg.exists()) continue
                    seg.inputStream().use { input ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                    }
                }
            }
            outputMp4.length() > 0L
        }.getOrDefault(false)
    }

    private fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String {
        return runCatching {
            URI(baseUrl).resolve(relativeOrAbsolute).toString()
        }.getOrDefault(relativeOrAbsolute)
    }
}
