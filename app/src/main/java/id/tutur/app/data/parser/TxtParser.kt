package id.tutur.app.data.parser

import java.io.InputStream
import java.nio.charset.StandardCharsets

object TxtParser {
    private val PARAGRAPH_SPLIT = Regex("\\n\\s*\\n+")

    fun parse(inputStream: InputStream, fallbackTitle: String): ParsedBook {
        val raw = try {
            inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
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
