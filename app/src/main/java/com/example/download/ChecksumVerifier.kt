package com.example.download

import android.content.Context
import android.net.Uri
import com.example.model.ChecksumResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object ChecksumVerifier {

    suspend fun computeFromFile(file: File): ChecksumResult? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) return@withContext null
        runCatching {
            file.inputStream().use { computeFromStream(it) }
        }.getOrNull()
    }

    suspend fun computeFromUri(context: Context, uri: Uri): ChecksumResult? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { computeFromStream(it) }
        }.getOrNull()
    }

    private fun computeFromStream(input: InputStream): ChecksumResult {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)

        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            md5.update(buffer, 0, read)
            sha1.update(buffer, 0, read)
            sha256.update(buffer, 0, read)
        }

        return ChecksumResult(
            md5 = md5.digest().toHex(),
            sha1 = sha1.digest().toHex(),
            sha256 = sha256.digest().toHex()
        )
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
