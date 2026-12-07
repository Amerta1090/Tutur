package id.tutur.app.data.parser

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets

object TxtParser {
    private const val MAX_TXT_BYTES = 20 * 1024 * 1024 // 20 MB defensive limit
    private val PARAGRAPH_SPLIT = Regex("\\n\\s*\\n+")

    fun parse(
        inputStream: InputStream,
        fallbackTitle: String,
        maxBytes: Int = MAX_TXT_BYTES,
    ): ParsedBook {
        val raw = try {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            inputStream.use { stream ->
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw BookParseException("Ukuran file TXT terlalu besar (maks ${maxBytes / (1024 * 1024).coerceAtLeast(1)} MB).")
                    }
                    out.write(buf, 0, read)
                }
            }
            out.toString(StandardCharsets.UTF_8.name())
        } catch (e: BookParseException) {
            throw e
        } catch (e: Exception) {
            throw BookParseException("Gagal membaca file TXT.", e)
        }

        val normalized = raw
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val paragraphs = PARAGRAPH_SPLIT.split(normalized)
            .map { block ->
                block.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
            }
            .filter { it.isNotBlank() }

        if (paragraphs.isEmpty()) {
            throw BookParseException("File teks kosong atau tidak mengandung bacaan.")
        }

        val title = cleanFallbackTitle(fallbackTitle)
        return ParsedBook(
            title = title,
            author = "Penulis Tidak Diketahui",
            format = "TXT",
            chapters = listOf(
                ParsedChapter(
                    title = title,
                    contentText = paragraphs.joinToString("\n\n"),
                ),
            ),
        )
    }
}
