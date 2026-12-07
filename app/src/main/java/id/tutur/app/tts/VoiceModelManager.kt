package id.tutur.app.tts

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

enum class VoiceDownloadPhase {
    IDLE,
    DOWNLOADING,
    EXTRACTING,
    DONE,
    ERROR,
}

data class VoiceDownloadProgress(
    val phase: VoiceDownloadPhase = VoiceDownloadPhase.IDLE,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null,
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

object VoiceModelManager {
    const val MODEL_DISPLAY_NAME = "Piper Indonesia (news_tts)"
    const val APPROX_DOWNLOAD_MB = 64
    const val MODEL_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-id_ID-news_tts-medium.tar.bz2"
    internal const val MIN_ARCHIVE_BYTES = 20_000_000L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val IO_BUFFER_SIZE = 32 * 1024

    fun isModelInstalled(context: Context): Boolean =
        SherpaPiperEngine.isModelAvailable(SherpaPiperEngine.defaultModelDir(context))

    fun installedSizeBytes(modelDir: File): Long {
        if (!modelDir.exists()) return 0L
        return modelDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun formatSizeMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 10.0) {
            String.format(Locale.US, "%.0f MB", mb)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }

    fun deleteModel(modelDir: File): Boolean {
        if (!modelDir.exists()) return true
        return modelDir.deleteRecursively()
    }

    suspend fun downloadAndInstall(
        context: Context,
        url: String = MODEL_URL,
        onProgress: (VoiceDownloadProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val targetDir = SherpaPiperEngine.defaultModelDir(context)
        val tmpArchive = File(context.cacheDir, "piper-id-download.tar.bz2.tmp")
        var connection: HttpURLConnection? = null

        try {
            if (tmpArchive.exists()) tmpArchive.delete()
            onProgress(VoiceDownloadProgress(phase = VoiceDownloadPhase.DOWNLOADING))

            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("Server mengembalikan kode HTTP $code")
            }

            val totalBytes = connection.contentLengthLong
            var downloaded = 0L
            var lastReported = 0L

            connection.inputStream.use { input ->
                FileOutputStream(tmpArchive).use { output ->
                    val buf = ByteArray(IO_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (downloaded - lastReported >= 256 * 1024 || (totalBytes > 0 && downloaded == totalBytes)) {
                            lastReported = downloaded
                            onProgress(
                                VoiceDownloadProgress(
                                    phase = VoiceDownloadPhase.DOWNLOADING,
                                    bytesDownloaded = downloaded,
                                    totalBytes = totalBytes,
                                ),
                            )
                        }
                    }
                }
            }

            if (downloaded < MIN_ARCHIVE_BYTES) {
                throw IOException("Unduhan tidak lengkap (${formatSizeMb(downloaded)}). Periksa koneksi internet.")
            }

            onProgress(
                VoiceDownloadProgress(
                    phase = VoiceDownloadPhase.EXTRACTING,
                    bytesDownloaded = downloaded,
                    totalBytes = totalBytes,
                ),
            )
            extractTarBz2Atomically(tmpArchive, targetDir)
            onProgress(VoiceDownloadProgress(phase = VoiceDownloadPhase.DONE, bytesDownloaded = downloaded, totalBytes = totalBytes))
        } finally {
            connection?.disconnect()
            tmpArchive.delete()
        }
    }

    /**
     * Extracts a Piper `.tar.bz2` archive into a sibling staging folder, validates
     * required files (`*.onnx`, `tokens.txt`, `espeak-ng-data/`), then atomically
     * swaps into [targetDir] so interrupted extractions never leave a corrupt model.
     */
    internal fun extractTarBz2Atomically(archiveFile: File, targetDir: File) {
        val parent = targetDir.parentFile ?: throw IOException("Direktori induk tidak valid")
        parent.mkdirs()
        val stagingDir = File(parent, "${targetDir.name}.staging")
        val backupDir = File(parent, "${targetDir.name}.old")

        if (stagingDir.exists()) stagingDir.deleteRecursively()
        stagingDir.mkdirs()

        try {
            val canonicalStaging = stagingDir.canonicalFile
            FileInputStream(archiveFile).use { fis ->
                BufferedInputStream(fis, IO_BUFFER_SIZE).use { bis ->
                    BZip2CompressorInputStream(bis).use { bzis ->
                        TarArchiveInputStream(bzis).use { tis ->
                            val buf = ByteArray(IO_BUFFER_SIZE)
                            var entry = tis.nextEntry
                            while (entry != null) {
                                val stripped = stripTopLevelDir(entry.name)
                                if (stripped.isNotEmpty()) {
                                    val outFile = File(stagingDir, stripped)
                                    val canonicalOut = outFile.canonicalFile
                                    if (!canonicalOut.path.startsWith(canonicalStaging.path + File.separator)) {
                                        throw IOException("Path arsip tidak aman: ${entry.name}")
                                    }
                                    if (entry.isDirectory) {
                                        outFile.mkdirs()
                                    } else {
                                        outFile.parentFile?.mkdirs()
                                        FileOutputStream(outFile).use { fos ->
                                            while (true) {
                                                val n = tis.read(buf)
                                                if (n == -1) break
                                                fos.write(buf, 0, n)
                                            }
                                        }
                                    }
                                }
                                entry = tis.nextEntry
                            }
                        }
                    }
                }
            }

            if (!SherpaPiperEngine.isModelAvailable(stagingDir)) {
                throw IOException("Arsip model tidak lengkap (file .onnx / tokens.txt / espeak-ng-data tidak ditemukan).")
            }

            if (backupDir.exists()) backupDir.deleteRecursively()
            val hadExisting = targetDir.exists()
            if (hadExisting && !targetDir.renameTo(backupDir)) {
                targetDir.deleteRecursively()
            }
            if (!stagingDir.renameTo(targetDir)) {
                if (backupDir.exists()) backupDir.renameTo(targetDir)
                throw IOException("Gagal memasang direktori model suara.")
            }
            if (backupDir.exists()) backupDir.deleteRecursively()
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            throw e
        }
    }

    internal fun stripTopLevelDir(entryName: String): String {
        val clean = entryName.trimStart('/').removePrefix("./")
        val slash = clean.indexOf('/')
        return if (slash >= 0) clean.substring(slash + 1) else clean
    }
}
