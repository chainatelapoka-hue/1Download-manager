package com.example.download

import android.net.Uri
import com.example.model.TorrentFileEntry
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

data class ParsedTorrentInfo(
    val name: String,
    val infoHashHex: String,
    val infoHashBytes: ByteArray,
    val trackers: List<String>,
    val pieceLength: Long,
    val totalLength: Long,
    val files: List<TorrentFileEntry>
)

object BencodeCodec {

    sealed interface BValue {
        data class BInt(val value: Long) : BValue
        data class BBytes(val value: ByteArray) : BValue {
            fun asString(): String = value.toString(Charsets.UTF_8)
        }
        data class BList(val items: List<BValue>) : BValue
        data class BDict(val entries: Map<String, BValue>, val rawBytes: ByteArray? = null) : BValue
    }

    fun decode(data: ByteArray): BValue? {
        val cursor = intArrayOf(0)
        return runCatching { parseNext(data, cursor) }.getOrNull()
    }

    private fun parseNext(data: ByteArray, cursor: IntArray): BValue {
        val start = cursor[0]
        return when (val ch = data[start].toInt().toChar()) {
            'i' -> {
                cursor[0]++
                val end = findChar(data, cursor[0], 'e')
                val num = data.copyOfRange(cursor[0], end).toString(Charsets.UTF_8).toLong()
                cursor[0] = end + 1
                BValue.BInt(num)
            }
            'l' -> {
                cursor[0]++
                val list = mutableListOf<BValue>()
                while (data[cursor[0]].toInt().toChar() != 'e') {
                    list += parseNext(data, cursor)
                }
                cursor[0]++
                BValue.BList(list)
            }
            'd' -> {
                cursor[0]++
                val map = linkedMapOf<String, BValue>()
                while (data[cursor[0]].toInt().toChar() != 'e') {
                    val key = parseNext(data, cursor) as BValue.BBytes
                    val value = parseNext(data, cursor)
                    map[key.asString()] = value
                }
                cursor[0]++
                BValue.BDict(map, data.copyOfRange(start, cursor[0]))
            }
            in '0'..'9' -> {
                val colon = findChar(data, cursor[0], ':')
                val len = data.copyOfRange(cursor[0], colon).toString(Charsets.UTF_8).toInt()
                val strStart = colon + 1
                val bytes = data.copyOfRange(strStart, strStart + len)
                cursor[0] = strStart + len
                BValue.BBytes(bytes)
            }
            else -> error("Invalid bencode token: $ch")
        }
    }

    private fun findChar(data: ByteArray, from: Int, target: Char): Int {
        for (i in from until data.size) {
            if (data[i].toInt().toChar() == target) return i
        }
        error("Missing delimiter $target")
    }
}

object TorrentParser {

    fun parseTorrentBytes(bytes: ByteArray): ParsedTorrentInfo? {
        val root = BencodeCodec.decode(bytes) as? BencodeCodec.BValue.BDict ?: return null
        val infoDict = root.entries["info"] as? BencodeCodec.BValue.BDict ?: return null
        val infoRaw = infoDict.rawBytes ?: return null
        val infoHashBytes = MessageDigest.getInstance("SHA-1").digest(infoRaw)
        val infoHashHex = infoHashBytes.joinToString("") { "%02x".format(it) }

        val name = (infoDict.entries["name"] as? BencodeCodec.BValue.BBytes)?.asString()
            ?: "torrent_$infoHashHex"
        val pieceLength = (infoDict.entries["piece length"] as? BencodeCodec.BValue.BInt)?.value ?: 262144L

        val trackers = mutableListOf<String>()
        (root.entries["announce"] as? BencodeCodec.BValue.BBytes)?.asString()?.let { trackers += it }
        val announceList = root.entries["announce-list"] as? BencodeCodec.BValue.BList
        announceList?.items?.forEach { tier ->
            (tier as? BencodeCodec.BValue.BList)?.items?.forEach { tr ->
                (tr as? BencodeCodec.BValue.BBytes)?.asString()?.let { trackers += it }
            }
        }

        val files = mutableListOf<TorrentFileEntry>()
        val rawFiles = infoDict.entries["files"] as? BencodeCodec.BValue.BList
        if (rawFiles != null) {
            rawFiles.items.forEachIndexed { idx, entry ->
                val fDict = entry as? BencodeCodec.BValue.BDict ?: return@forEachIndexed
                val len = (fDict.entries["length"] as? BencodeCodec.BValue.BInt)?.value ?: 0L
                val pathList = (fDict.entries["path"] as? BencodeCodec.BValue.BList)?.items
                    ?.mapNotNull { (it as? BencodeCodec.BValue.BBytes)?.asString() }
                    ?: listOf("file_$idx")
                files += TorrentFileEntry(idx, pathList.joinToString("/"), len, selected = true)
            }
        } else {
            val len = (infoDict.entries["length"] as? BencodeCodec.BValue.BInt)?.value ?: 0L
            files += TorrentFileEntry(0, name, len, selected = true)
        }

        val totalLen = files.sumOf { it.length }
        return ParsedTorrentInfo(
            name = name,
            infoHashHex = infoHashHex,
            infoHashBytes = infoHashBytes,
            trackers = trackers.distinct(),
            pieceLength = pieceLength,
            totalLength = totalLen,
            files = files
        )
    }

    fun parseMagnetUri(magnetUri: String): ParsedTorrentInfo? {
        if (!magnetUri.startsWith("magnet:?", ignoreCase = true)) return null
        val uri = runCatching { Uri.parse(magnetUri) }.getOrNull() ?: return null
        val xts = uri.getQueryParameters("xt")
        val btih = xts.firstOrNull { it.startsWith("urn:btih:", ignoreCase = true) }
            ?.substringAfter("urn:btih:")
            ?.trim()
            ?: return null

        val hashBytes = if (btih.length == 40) {
            btih.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        } else if (btih.length == 32) {
            decodeBase32(btih)
        } else {
            return null
        }

        val hashHex = hashBytes.joinToString("") { "%02x".format(it) }
        val dn = uri.getQueryParameter("dn")?.takeIf { it.isNotBlank() } ?: "Magnet_$hashHex"
        val trackers = uri.getQueryParameters("tr").filter { it.isNotBlank() }.distinct()

        return ParsedTorrentInfo(
            name = dn,
            infoHashHex = hashHex,
            infoHashBytes = hashBytes,
            trackers = trackers,
            pieceLength = 262144L,
            totalLength = -1L,
            files = listOf(TorrentFileEntry(0, dn, -1L, selected = true))
        )
    }

    fun urlEncodeBytes(bytes: ByteArray): String {
        val sb = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if ((c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) ||
                (c in '0'.code..'9'.code) || c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
            ) {
                sb.append(c.toChar())
            } else {
                sb.append("%%%02X".format(c))
            }
        }
        return sb.toString()
    }

    private fun decodeBase32(input: String): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bitsLeft = 0
        for (ch in input.uppercase()) {
            val idx = alphabet.indexOf(ch)
            if (idx < 0) continue
            buffer = (buffer shl 5) or idx
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.write((buffer shr (bitsLeft - 8)) and 0xFF)
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }
}
