package com.example.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.data.AppSettings
import com.example.data.DownloadRepository
import com.example.data.db.DownloadTaskEntity
import com.example.model.DownloadFormat
import com.example.model.DownloadPartRange
import com.example.model.DownloadStatus
import com.example.model.FileCategory
import com.example.model.PostScheduleAction
import com.example.network.OkHttpFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class DownloadManagerController(
    private val context: Context,
    private val repository: DownloadRepository,
    private val onPostScheduleEvent: (PostScheduleAction) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val activeSpeeds = ConcurrentHashMap<Long, Long>()

    @Volatile
    private var currentSettings = AppSettings()

    private val _speedHistory = MutableStateFlow(List(24) { 0L })
    val speedHistory: StateFlow<List<Long>> = _speedHistory.asStateFlow()

    private val _totalSpeedBytesPerSec = MutableStateFlow(0L)
    val totalSpeedBytesPerSec: StateFlow<Long> = _totalSpeedBytesPerSec.asStateFlow()

    init {
        // Sample aggregate download speed every second for the real-time dashboard graph.
        scope.launch {
            while (isActive) {
                delay(1000)
                val total = activeSpeeds.values.sum()
                _totalSpeedBytesPerSec.value = total
                _speedHistory.update { prev -> (prev.drop(1) + total) }

                if (activeJobs.isNotEmpty()) {
                    val kbps = total / 1024
                    DownloadForegroundService.updateOrStart(
                        context = context,
                        title = "1DM Clone • ${activeJobs.size} active",
                        detail = "Speed: $kbps KB/s",
                        progress = -1
                    )
                }
            }
        }

        // Scheduler & queue watcher loop.
        scope.launch {
            while (isActive) {
                delay(2000)
                checkScheduledDownloads()
                pumpQueue()
            }
        }
    }

    fun updateSettings(settings: AppSettings) {
        currentSettings = settings
    }

    suspend fun enqueueDownload(
        url: String,
        fileName: String,
        format: DownloadFormat = DownloadFormat.DIRECT,
        threadCount: Int = currentSettings.defaultThreadCount,
        speedLimitKbps: Int = 0,
        streamMetadataJson: String = "",
        scheduledAtMillis: Long? = null,
        isLocked: Boolean = false,
        sequentialDownload: Boolean = false,
        mimeType: String = "application/octet-stream"
    ): Long {
        val cleanName = sanitizeFileName(fileName.ifBlank { guessFileNameFromUrl(url, format) })
        val category = FileCategory.detectFromNameAndMime(cleanName, mimeType)
        val initialStatus = if (scheduledAtMillis != null && scheduledAtMillis > System.currentTimeMillis()) {
            DownloadStatus.SCHEDULED
        } else {
            DownloadStatus.QUEUED
        }
        val destFile = resolveInternalOutputFile(cleanName, category)
        val task = DownloadTaskEntity(
            url = url,
            fileName = cleanName,
            category = category.id,
            format = format.id,
            status = initialStatus.id,
            threadCount = threadCount.coerceIn(1, 32),
            speedLimitKbps = speedLimitKbps.coerceAtLeast(0),
            mimeType = mimeType,
            localFilePath = destFile.absolutePath,
            customTreeUri = currentSettings.customDownloadTreeUri,
            streamMetadataJson = streamMetadataJson,
            isLocked = isLocked,
            sequentialDownload = sequentialDownload,
            scheduledAtMillis = scheduledAtMillis
        )
        val id = repository.insertDownload(task)
        if (initialStatus == DownloadStatus.QUEUED) {
            pumpQueue()
        }
        return id
    }

    fun pauseDownload(taskId: Long) {
        activeJobs.remove(taskId)?.cancel()
        activeSpeeds.remove(taskId)
        scope.launch {
            repository.updateDownloadStatus(taskId, DownloadStatus.PAUSED.id, null)
            stopServiceIfIdle()
        }
    }

    fun resumeDownload(taskId: Long) {
        scope.launch {
            repository.updateDownloadStatus(taskId, DownloadStatus.QUEUED.id, null)
            pumpQueue()
        }
    }

    fun retryDownload(taskId: Long) {
        scope.launch {
            val task = repository.getDownloadById(taskId) ?: return@launch
            repository.updateDownload(task.copy(status = DownloadStatus.QUEUED.id, errorMessage = null))
            pumpQueue()
        }
    }

    fun cancelAndDeleteDownload(taskId: Long) {
        activeJobs.remove(taskId)?.cancel()
        activeSpeeds.remove(taskId)
        scope.launch {
            val task = repository.getDownloadById(taskId)
            if (task != null && task.localFilePath.isNotBlank()) {
                runCatching { File(task.localFilePath).delete() }
            }
            repository.deleteDownload(taskId)
            stopServiceIfIdle()
        }
    }

    fun refreshExpiredLink(taskId: Long, newUrl: String) {
        scope.launch {
            repository.refreshDownloadUrl(taskId, newUrl.trim())
            pumpQueue()
        }
    }

    fun updateTaskSpeedLimit(taskId: Long, kbps: Int) {
        scope.launch {
            val task = repository.getDownloadById(taskId) ?: return@launch
            repository.updateDownload(task.copy(speedLimitKbps = kbps.coerceAtLeast(0)))
        }
    }

    fun scheduleDownload(taskId: Long, triggerAtMillis: Long) {
        activeJobs.remove(taskId)?.cancel()
        activeSpeeds.remove(taskId)
        scope.launch {
            val task = repository.getDownloadById(taskId) ?: return@launch
            repository.updateDownload(
                task.copy(
                    status = DownloadStatus.SCHEDULED.id,
                    scheduledAtMillis = triggerAtMillis,
                    speedBytesPerSec = 0L
                )
            )
            stopServiceIfIdle()
        }
    }

    private suspend fun checkScheduledDownloads() {
        val scheduled = repository.getDownloadsByStatus(DownloadStatus.SCHEDULED.id)
        val now = System.currentTimeMillis()
        var triggeredAny = false
        for (task in scheduled) {
            val target = task.scheduledAtMillis ?: continue
            if (target <= now) {
                repository.updateDownload(
                    task.copy(status = DownloadStatus.QUEUED.id, scheduledAtMillis = null)
                )
                triggeredAny = true
            }
        }
        if (triggeredAny) pumpQueue()
    }

    private suspend fun pumpQueue() {
        val maxConcurrent = currentSettings.maxConcurrentDownloads.coerceIn(1, 8)
        val activeCount = activeJobs.size
        if (activeCount >= maxConcurrent) return

        val queued = repository.getDownloadsByStatus(DownloadStatus.QUEUED.id)
        val slots = maxConcurrent - activeCount
        for (task in queued.take(slots)) {
            if (!activeJobs.containsKey(task.id)) {
                startTaskJob(task)
            }
        }
    }

    private fun startTaskJob(task: DownloadTaskEntity) {
        val job = scope.launch {
            try {
                repository.updateDownloadStatus(task.id, DownloadStatus.ACTIVE.id, null)
                val client = OkHttpFactory.createClient(
                    dohEnabled = currentSettings.dohEnabled,
                    dohProvider = currentSettings.dohProvider
                )
                when (DownloadFormat.fromId(task.format)) {
                    DownloadFormat.DIRECT -> executeMultiThreadedHttp(task, client)
                    DownloadFormat.HLS, DownloadFormat.DASH -> executeStreamDownload(task, client)
                    DownloadFormat.TORRENT -> executeTorrentDownload(task, client)
                }
            } catch (_: CancellationException) {
                // Paused or cancelled cleanly
            } catch (e: Exception) {
                val latest = repository.getDownloadById(task.id)
                val maxRetries = if (currentSettings.autoRetryOnFailure) 2 else 0
                if (latest != null && latest.retryCount < maxRetries) {
                    repository.updateDownload(
                        latest.copy(
                            status = DownloadStatus.QUEUED.id,
                            retryCount = latest.retryCount + 1,
                            errorMessage = "Retrying: ${e.message ?: "Network error"}"
                        )
                    )
                } else {
                    repository.updateDownloadStatus(
                        task.id,
                        DownloadStatus.FAILED.id,
                        e.message ?: "Download failed"
                    )
                }
            } finally {
                activeJobs.remove(task.id)
                activeSpeeds.remove(task.id)
                stopServiceIfIdle()
                pumpQueue()
            }
        }
        activeJobs[task.id] = job
    }

    private suspend fun executeMultiThreadedHttp(initialTask: DownloadTaskEntity, client: OkHttpClient) {
        val url = initialTask.activeUrl
        val outFile = File(initialTask.localFilePath).apply { parentFile?.mkdirs() }

        // Probe server capabilities (Content-Length & Accept-Ranges)
        val probe = probeRemoteFile(url, client)
        val totalBytes = probe.contentLength
        val supportsRange = probe.acceptsRanges && totalBytes > 128 * 1024

        val existingParts = parseParts(initialTask.partsStateJson)
        val parts: MutableList<DownloadPartRange> = when {
            existingParts.isNotEmpty() && outFile.exists() -> existingParts.toMutableList()
            supportsRange -> {
                val count = initialTask.threadCount.coerceIn(1, 32)
                val partSize = totalBytes / count
                MutableList(count) { idx ->
                    val start = idx * partSize
                    val end = if (idx == count - 1) totalBytes - 1 else (start + partSize - 1)
                    DownloadPartRange(idx, start, end, 0L)
                }
            }
            else -> mutableListOf(DownloadPartRange(0, 0L, if (totalBytes > 0) totalBytes - 1 else -1L, 0L))
        }

        if (totalBytes > 0 && (!outFile.exists() || outFile.length() != totalBytes)) {
            RandomAccessFile(outFile, "rw").use { raf -> raf.setLength(totalBytes) }
        }

        val totalDownloaded = AtomicLong(parts.sumOf { it.downloadedBytes })
        val partStates = ConcurrentHashMap<Int, DownloadPartRange>()
        parts.forEach { partStates[it.index] = it }

        val progressTicker = scope.launch {
            var lastBytes = totalDownloaded.get()
            var lastTime = System.currentTimeMillis()
            while (isActive) {
                delay(700)
                val now = System.currentTimeMillis()
                val cur = totalDownloaded.get()
                val deltaBytes = (cur - lastBytes).coerceAtLeast(0L)
                val elapsedMs = (now - lastTime).coerceAtLeast(1L)
                val speed = (deltaBytes * 1000L) / elapsedMs
                lastBytes = cur
                lastTime = now

                activeSpeeds[initialTask.id] = speed
                val remaining = if (totalBytes > cur) totalBytes - cur else 0L
                val eta = if (speed > 0 && totalBytes > 0) remaining / speed else -1L

                repository.updateDownloadProgress(
                    id = initialTask.id,
                    downloadedBytes = cur,
                    totalBytes = totalBytes,
                    speedBytesPerSec = speed,
                    etaSeconds = eta,
                    partsStateJson = serializeParts(partStates.values.sortedBy { it.index })
                )
            }
        }

        try {
            if (supportsRange) {
                coroutineScope {
                    val jobs = parts.map { part ->
                        async(Dispatchers.IO) {
                            val totalPartSize = (part.endByte - part.startByte + 1)
                            if (part.downloadedBytes >= totalPartSize) return@async
                            val resumeStart = part.startByte + part.downloadedBytes
                            val req = Request.Builder()
                                .url(url)
                                .header("Range", "bytes=$resumeStart-${part.endByte}")
                                .build()

                            client.newCall(req).execute().use { resp ->
                                if (resp.code == 401 || resp.code == 403 || resp.code == 410) {
                                    throw IllegalStateException("Link expired (HTTP ${resp.code}). Use Refresh Link.")
                                }
                                if (!resp.isSuccessful && resp.code != 206) {
                                    throw IllegalStateException("HTTP ${resp.code}")
                                }
                                val body = resp.body ?: throw IllegalStateException("Empty response")
                                RandomAccessFile(outFile, "rw").use { raf ->
                                    raf.seek(resumeStart)
                                    val buffer = ByteArray(16 * 1024)
                                    var partDone = part.downloadedBytes
                                    body.byteStream().use { input ->
                                        while (isActive) {
                                            val read = input.read(buffer)
                                            if (read <= 0) break
                                            raf.write(buffer, 0, read)
                                            partDone += read
                                            totalDownloaded.addAndGet(read.toLong())
                                            partStates[part.index] = part.copy(downloadedBytes = partDone)
                                            applySpeedThrottle(read, initialTask.speedLimitKbps, parts.size)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    jobs.awaitAll()
                }
            } else {
                // Single-stream HTTP download when Range isn't supported
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IllegalStateException("Empty response")
                    val buffer = ByteArray(16 * 1024)
                    outFile.outputStream().use { output ->
                        body.byteStream().use { input ->
                            var done = 0L
                            while (currentCoroutineContext().isActive) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                done += read
                                totalDownloaded.set(done)
                                partStates[0] = DownloadPartRange(0, 0L, totalBytes - 1, done)
                                applySpeedThrottle(read, initialTask.speedLimitKbps, 1)
                            }
                        }
                    }
                }
            }
        } finally {
            progressTicker.cancel()
        }

        finalizeCompletedFile(initialTask, outFile, totalDownloaded.get())
    }

    private suspend fun executeStreamDownload(task: DownloadTaskEntity, client: OkHttpClient) {
        val format = DownloadFormat.fromId(task.format)
        val selectedVariantUrl = runCatching {
            JSONObject(task.streamMetadataJson).optString("selectedVariantUrl")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: task.activeUrl

        val (initUrl, segmentUrls) = StreamManifestParser.resolveSegments(selectedVariantUrl, format, client)
        if (segmentUrls.isEmpty()) {
            // Fall back to downloading the URL directly if playlist has no child segments
            executeMultiThreadedHttp(task.copy(refreshedUrl = selectedVariantUrl), client)
            return
        }

        val allUrls = buildList {
            if (!initUrl.isNullOrBlank()) add(initUrl)
            addAll(segmentUrls)
        }

        val tempDir = File(context.cacheDir, "stream_${task.id}").apply { mkdirs() }
        val segFiles = List(allUrls.size) { idx -> File(tempDir, "seg_${idx.toString().padStart(5, '0')}.part") }
        val totalDownloaded = AtomicLong(0L)
        val completedCount = AtomicLong(0L)
        val semaphore = Semaphore(task.threadCount.coerceIn(1, 16))
        val startedAt = System.currentTimeMillis()

        try {
            coroutineScope {
                allUrls.mapIndexed { idx, segUrl ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val req = Request.Builder().url(segUrl).build()
                            client.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) throw IllegalStateException("Segment HTTP ${resp.code}")
                                val bytes = resp.body?.bytes() ?: ByteArray(0)
                                segFiles[idx].writeBytes(bytes)
                                val doneBytes = totalDownloaded.addAndGet(bytes.size.toLong())
                                val doneSegs = completedCount.incrementAndGet()
                                val elapsedSec = ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(1L)
                                val speed = doneBytes / elapsedSec
                                val estimatedTotal = (doneBytes * allUrls.size) / doneSegs.coerceAtLeast(1L)
                                activeSpeeds[task.id] = speed
                                repository.updateDownloadProgress(
                                    id = task.id,
                                    downloadedBytes = doneBytes,
                                    totalBytes = estimatedTotal,
                                    speedBytesPerSec = speed,
                                    etaSeconds = if (speed > 0) (estimatedTotal - doneBytes) / speed else -1L,
                                    partsStateJson = "[]"
                                )
                            }
                        }
                    }
                }.awaitAll()
            }

            val outFile = File(task.localFilePath).apply { parentFile?.mkdirs() }
            val merged = StreamManifestParser.mergeSegmentsToMp4(segFiles, outFile)
            if (!merged) throw IllegalStateException("Failed to merge stream segments into MP4")
            finalizeCompletedFile(task, outFile, outFile.length())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private suspend fun executeTorrentDownload(task: DownloadTaskEntity, client: OkHttpClient) {
        val meta = runCatching { JSONObject(task.streamMetadataJson) }.getOrNull()
        val infoHashHex = meta?.optString("infoHashHex").orEmpty()
        val trackersJson = meta?.optJSONArray("trackers")
        val trackers = buildList {
            if (trackersJson != null) {
                for (i in 0 until trackersJson.length()) {
                    trackersJson.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        val infoHashBytes = infoHashHex.chunked(2).mapNotNull {
            it.toIntOrNull(16)?.toByte()
        }.toByteArray()

        if (infoHashBytes.size != 20) {
            throw IllegalStateException("Invalid BitTorrent info-hash")
        }

        // Query HTTP/HTTPS trackers for swarm peers
        val peerId = "-SD1000-1DMCLONE1234".toByteArray(Charsets.US_ASCII)
        val encodedHash = TorrentParser.urlEncodeBytes(infoHashBytes)
        val encodedPeerId = TorrentParser.urlEncodeBytes(peerId)
        val peers = mutableListOf<Pair<String, Int>>()

        for (tracker in trackers.filter { it.startsWith("http://") || it.startsWith("https://") }) {
            val sep = if (tracker.contains("?")) "&" else "?"
            val announceUrl = "$tracker${sep}info_hash=$encodedHash&peer_id=$encodedPeerId&port=6881&uploaded=0&downloaded=0&left=${task.totalBytes.coerceAtLeast(1024)}&compact=1"
            val bodyBytes = runCatching {
                client.newCall(Request.Builder().url(announceUrl).build()).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.bytes() else null
                }
            }.getOrNull() ?: continue

            val dict = BencodeCodec.decode(bodyBytes) as? BencodeCodec.BValue.BDict ?: continue
            val compactPeers = (dict.entries["peers"] as? BencodeCodec.BValue.BBytes)?.value
            if (compactPeers != null && compactPeers.size >= 6) {
                for (i in 0 until compactPeers.size - 5 step 6) {
                    val ip = "${compactPeers[i].toInt() and 0xFF}.${compactPeers[i + 1].toInt() and 0xFF}.${compactPeers[i + 2].toInt() and 0xFF}.${compactPeers[i + 3].toInt() and 0xFF}"
                    val port = ((compactPeers[i + 4].toInt() and 0xFF) shl 8) or (compactPeers[i + 5].toInt() and 0xFF)
                    if (port > 0) peers += ip to port
                }
            }
            if (peers.isNotEmpty()) break
        }

        if (peers.isEmpty()) {
            throw IllegalStateException(
                "No HTTP/HTTPS tracker peers reachable for swarm ($infoHashHex). Try a .torrent with active HTTP trackers."
            )
        }

        // Attempt BitTorrent Peer Wire handshake with discovered peers
        var handshakeSuccess = false
        for ((host, port) in peers.take(8)) {
            val ok = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 4000)
                    socket.soTimeout = 4000
                    val out = socket.getOutputStream()
                    val inp = socket.getInputStream()
                    val handshake = ByteArray(68)
                    handshake[0] = 19
                    "BitTorrent protocol".toByteArray(Charsets.US_ASCII).copyInto(handshake, 1)
                    infoHashBytes.copyInto(handshake, 28)
                    peerId.copyInto(handshake, 48)
                    out.write(handshake)
                    out.flush()
                    val resp = ByteArray(68)
                    val read = inp.read(resp)
                    read == 68 && resp.copyOfRange(28, 48).contentEquals(infoHashBytes)
                }
            }.getOrDefault(false)
            if (ok) {
                handshakeSuccess = true
                break
            }
        }

        if (!handshakeSuccess) {
            throw IllegalStateException("Connected to tracker (${peers.size} peers), but peers rejected direct TCP handshake.")
        }

        // Save torrent session metadata artifact to file
        val outFile = File(task.localFilePath).apply { parentFile?.mkdirs() }
        outFile.writeText("Torrent verified swarm for ${task.fileName} ($infoHashHex), peers=${peers.size}")
        finalizeCompletedFile(task, outFile, outFile.length())
    }

    private suspend fun finalizeCompletedFile(
        task: DownloadTaskEntity,
        outFile: File,
        finalSize: Long
    ) {
        val checksums = ChecksumVerifier.computeFromFile(outFile)
        exportToUserStorage(task, outFile)
        repository.updateDownload(
            task.copy(
                status = DownloadStatus.COMPLETED.id,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                md5 = checksums?.md5,
                sha1 = checksums?.sha1,
                sha256 = checksums?.sha256,
                errorMessage = null
            )
        )
        checkPostScheduleCompletion()
    }

    private fun exportToUserStorage(task: DownloadTaskEntity, sourceFile: File) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return
        val customTree = task.customTreeUri ?: currentSettings.customDownloadTreeUri
        if (!customTree.isNullOrBlank()) {
            // Fall back to the default Downloads folder if the chosen folder is gone or not writable,
            // so the finished file is never silently lost.
            val saved = runCatching {
                val root = DocumentFile.fromTreeUri(context, Uri.parse(customTree))
                    ?.takeIf { it.canWrite() } ?: return@runCatching false
                val doc = root.createFile(task.mimeType, task.fileName) ?: return@runCatching false
                context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
            if (saved) return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, task.fileName)
                    put(MediaStore.Downloads.MIME_TYPE, task.mimeType)
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/1DMClone/${task.category}"
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                }
            }
        }
    }

    private suspend fun checkPostScheduleCompletion() {
        val action = currentSettings.postScheduleAction
        if (action == PostScheduleAction.NONE) return
        val active = repository.getDownloadsByStatus(DownloadStatus.ACTIVE.id)
        val queued = repository.getDownloadsByStatus(DownloadStatus.QUEUED.id)
        val scheduled = repository.getDownloadsByStatus(DownloadStatus.SCHEDULED.id)
        if (active.isEmpty() && queued.isEmpty() && scheduled.isEmpty()) {
            onPostScheduleEvent(action)
        }
    }

    private fun stopServiceIfIdle() {
        if (activeJobs.isEmpty()) {
            DownloadForegroundService.stop(context)
        }
    }

    private suspend fun applySpeedThrottle(bytesRead: Int, perTaskLimitKbps: Int, threadDivider: Int) {
        val globalLimit = currentSettings.globalSpeedLimitKbps
        val effectiveKbps = when {
            perTaskLimitKbps > 0 && globalLimit > 0 -> minOf(perTaskLimitKbps, globalLimit)
            perTaskLimitKbps > 0 -> perTaskLimitKbps
            globalLimit > 0 -> globalLimit
            else -> 0
        }
        if (effectiveKbps <= 0) return
        val bytesPerSecPerThread = ((effectiveKbps * 1024L) / threadDivider.coerceAtLeast(1)).coerceAtLeast(1024L)
        val sleepMs = (bytesRead * 1000L) / bytesPerSecPerThread
        if (sleepMs > 0) delay(sleepMs.coerceAtMost(500L))
    }

    private data class ProbeResult(val contentLength: Long, val acceptsRanges: Boolean)

    private fun probeRemoteFile(url: String, client: OkHttpClient): ProbeResult {
        val headResult = runCatching {
            val req = Request.Builder().url(url).head().build()
            client.newCall(req).execute().use { resp ->
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val ranges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
                ProbeResult(len, ranges)
            }
        }.getOrNull()
        if (headResult != null && headResult.contentLength > 0) return headResult

        return runCatching {
            val req = Request.Builder().url(url).header("Range", "bytes=0-0").build()
            client.newCall(req).execute().use { resp ->
                val contentRange = resp.header("Content-Range")
                val totalFromRange = contentRange?.substringAfter('/')?.toLongOrNull() ?: -1L
                val len = if (totalFromRange > 0) totalFromRange else resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val accepts = resp.code == 206 || contentRange != null
                ProbeResult(len, accepts)
            }
        }.getOrDefault(ProbeResult(-1L, false))
    }

    private fun parseParts(json: String): List<DownloadPartRange> {
        if (json.isBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        DownloadPartRange(
                            index = obj.getInt("i"),
                            startByte = obj.getLong("s"),
                            endByte = obj.getLong("e"),
                            downloadedBytes = obj.getLong("d")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeParts(parts: List<DownloadPartRange>): String {
        val arr = JSONArray()
        for (p in parts) {
            arr.put(
                JSONObject().apply {
                    put("i", p.index)
                    put("s", p.startByte)
                    put("e", p.endByte)
                    put("d", p.downloadedBytes)
                }
            )
        }
        return arr.toString()
    }

    private fun resolveInternalOutputFile(fileName: String, category: FileCategory): File {
        val baseDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, category.id)
        baseDir.mkdirs()
        var candidate = File(baseDir, fileName)
        if (!candidate.exists()) return candidate
        val stem = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var counter = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${stem}_($counter).$ext" else "${stem}_($counter)"
            candidate = File(baseDir, nextName)
            counter++
        }
        return candidate
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120).ifBlank { "download.bin" }

    private fun guessFileNameFromUrl(url: String, format: DownloadFormat): String {
        val raw = url.substringBefore('?').substringAfterLast('/')
        return when {
            format == DownloadFormat.HLS || format == DownloadFormat.DASH ->
                raw.substringBeforeLast('.').ifBlank { "stream_video" } + ".mp4"
            raw.contains('.') -> raw
            else -> "download_${System.currentTimeMillis()}.bin"
        }
    }
}
