package id.tutur.app.tts

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class VoiceModelManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun extractTarBz2AtomicallyInstallsValidModel() {
        val archive = createTarBz2(
            mapOf(
                "vits-piper-id_ID-news_tts-medium/id_ID-news_tts-medium.onnx" to "onnx-bytes",
                "vits-piper-id_ID-news_tts-medium/tokens.txt" to "a 0\nb 1\n",
                "vits-piper-id_ID-news_tts-medium/espeak-ng-data/phontab" to "data",
            ),
        )
        val targetDir = File(tempFolder.root, "models/piper-id")

        VoiceModelManager.extractTarBz2Atomically(archive, targetDir)

        assertTrue(SherpaPiperEngine.isModelAvailable(targetDir))
        assertTrue(VoiceModelManager.installedSizeBytes(targetDir) > 0L)
        assertFalse(File(targetDir.parentFile, "piper-id.staging").exists())
    }

    @Test
    fun extractTarBz2AtomicallyPreservesExistingModelOnIncompleteArchive() {
        val targetDir = File(tempFolder.root, "models/piper-id")
        targetDir.mkdirs()
        File(targetDir, "existing.onnx").writeText("keep-me")
        File(targetDir, "tokens.txt").writeText("a 0")
        File(targetDir, "espeak-ng-data").mkdirs()

        val brokenArchive = createTarBz2(
            mapOf("vits-piper-id_ID-news_tts-medium/id_ID-news_tts-medium.onnx" to "only-onnx"),
        )

        try {
            VoiceModelManager.extractTarBz2Atomically(brokenArchive, targetDir)
            fail("Expected IOException for incomplete model archive")
        } catch (_: IOException) {
            // Expected
        }

        assertEquals("keep-me", File(targetDir, "existing.onnx").readText())
        assertFalse(File(targetDir.parentFile, "piper-id.staging").exists())
    }

    @Test
    fun extractTarBz2RejectsZipSlipTraversal() {
        val maliciousArchive = createTarBz2(
            mapOf("top/../../evil.txt" to "pwned"),
        )
        val targetDir = File(tempFolder.root, "models/piper-id")

        try {
            VoiceModelManager.extractTarBz2Atomically(maliciousArchive, targetDir)
            fail("Expected IOException for path traversal")
        } catch (_: IOException) {
            // Expected
        }
        assertFalse(File(tempFolder.root, "evil.txt").exists())
    }

    @Test
    fun formatSizeMbAndStripTopLevelDirWork() {
        assertEquals("64 MB", VoiceModelManager.formatSizeMb(64L * 1024L * 1024L))
        assertEquals("2.5 MB", VoiceModelManager.formatSizeMb((2.5 * 1024 * 1024).toLong()))
        assertEquals("tokens.txt", VoiceModelManager.stripTopLevelDir("vits-piper/tokens.txt"))
        assertEquals("espeak-ng-data/phontab", VoiceModelManager.stripTopLevelDir("./vits-piper/espeak-ng-data/phontab"))
    }

    private fun createTarBz2(entries: Map<String, String>): File {
        val file = tempFolder.newFile("test-${System.nanoTime()}.tar.bz2")
        FileOutputStream(file).use { fos ->
            BZip2CompressorOutputStream(fos).use { bzos ->
                TarArchiveOutputStream(bzos).use { tos ->
                    tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    for ((name, content) in entries) {
                        val bytes = content.toByteArray()
                        val entry = TarArchiveEntry(name).apply { size = bytes.size.toLong() }
                        tos.putArchiveEntry(entry)
                        tos.write(bytes)
                        tos.closeArchiveEntry()
                    }
                }
            }
        }
        return file
    }
}
