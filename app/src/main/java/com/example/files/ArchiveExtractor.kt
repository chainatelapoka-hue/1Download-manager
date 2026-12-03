package com.example.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

data class ArchiveExtractResult(
    val success: Boolean,
    val outputDir: File? = null,
    val extractedFiles: Int = 0,
    val message: String
)

object ArchiveExtractor {

    suspend fun extractArchive(archiveFile: File): ArchiveExtractResult = withContext(Dispatchers.IO) {
        if (!archiveFile.exists() || !archiveFile.isFile) {
            return@withContext ArchiveExtractResult(false, message = "Archive file not found.")
        }

        val ext = archiveFile.extension.lowercase()
        if (ext == "rar") {
            return@withContext ArchiveExtractResult(
                success = false,
                message = "RAR archives use proprietary compression; built-in extraction currently supports .zip archives."
            )
        }

        if (ext != "zip") {
            return@withContext ArchiveExtractResult(
                success = false,
                message = "Unsupported archive format: .$ext"
            )
        }

        val destDir = File(archiveFile.parentFile, "${archiveFile.nameWithoutExtension}_extracted")
        destDir.mkdirs()
        val destCanonical = destDir.canonicalPath

        return@withContext runCatching {
            var count = 0
            ZipInputStream(archiveFile.inputStream().buffered()).use { zis ->
                val buffer = ByteArray(16 * 1024)
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    // Zip-slip path traversal check
                    if (!outFile.canonicalPath.startsWith(destCanonical + File.separator)) {
                        throw SecurityException("Blocked unsafe zip path: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                fos.write(buffer, 0, read)
                            }
                        }
                        count++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            ArchiveExtractResult(
                success = true,
                outputDir = destDir,
                extractedFiles = count,
                message = "Extracted $count file(s) to ${destDir.name}"
            )
        }.getOrElse { err ->
            ArchiveExtractResult(
                success = false,
                message = err.message ?: "Failed to extract ZIP archive"
            )
        }
    }
}
