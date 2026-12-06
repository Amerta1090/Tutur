package id.tutur.app.data.parser

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.InputStream

object PdfParser {
    private const val PAGES_PER_CHAPTER = 20

    private val HYPHEN_BREAK = Regex("([\\p{L}])-\\s*\\n\\s*([\\p{L}])")
    private val PAGE_NUMBER_LINE = Regex(
        "^(?:[-–—]\\s*)?(?:(?:halaman|hal\\.?|page)\\s+)?\\d{1,4}(?:\\s*[-–—])?$",
        RegexOption.IGNORE_CASE,
    )
    private val MULTI_SPACE = Regex("[ \\t]{2,}")

    fun parse(inputStream: InputStream, fallbackTitle: String): ParsedBook {
        val doc = try {
            PDDocument.load(inputStream)
        } catch (e: Exception) {
            throw BookParseException("File PDF rusak, terkunci sandi, atau tidak valid.", e)
        }

        return doc.use { pdf ->
            if (pdf.isEncrypted) {
                throw BookParseException("PDF terkunci sandi belum didukung.")
            }

            val totalPages = pdf.numberOfPages
            if (totalPages <= 0) {
                throw BookParseException("File PDF tidak memiliki halaman.")
            }

            val pdfTitle = pdf.documentInformation?.title?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: cleanFallbackTitle(fallbackTitle)
            val pdfAuthor = pdf.documentInformation?.author?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "Penulis Tidak Diketahui"

            val stripper = PDFTextStripper()
            val chapters = mutableListOf<ParsedChapter>()
            var startPage = 1
            while (startPage <= totalPages) {
                val endPage = minOf(startPage + PAGES_PER_CHAPTER - 1, totalPages)
                stripper.startPage = startPage
                stripper.endPage = endPage
                val cleaned = cleanPdfText(stripper.getText(pdf))
                if (cleaned.isNotBlank()) {
                    val chapterTitle = if (totalPages <= PAGES_PER_CHAPTER) {
                        pdfTitle
                    } else {
                        "Halaman $startPage–$endPage"
                    }
                    chapters.add(ParsedChapter(title = chapterTitle, contentText = cleaned))
                }
                startPage = endPage + 1
            }

            if (chapters.isEmpty()) {
                throw BookParseException(
                    "PDF tidak mengandung teks (kemungkinan hasil pindaian gambar).",
                )
            }

            ParsedBook(
                title = pdfTitle,
                author = pdfAuthor,
                format = "PDF",
                chapters = chapters,
            )
        }
    }

    /**
     * Membersihkan hasil ekstraksi PDF:
     * 1. Sambung pemenggalan kata akhir baris (`mem-\nbaca` -> `membaca`).
     * 2. Hapus baris nomor halaman berdiri sendiri (`- 12 -`, `Halaman 4`, `12`).
     * 3. Gabungkan soft-wrap baris dalam satu paragraf, pertahankan batas paragraf.
     */
    fun cleanPdfText(rawText: String): String {
        val normalized = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val dehyphenated = HYPHEN_BREAK.replace(normalized, "$1$2")

        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()

        fun flushParagraph() {
            val text = MULTI_SPACE.replace(current.toString().trim(), " ")
            if (text.isNotEmpty()) paragraphs.add(text)
            current.setLength(0)
        }

        for (rawLine in dehyphenated.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                flushParagraph()
                continue
            }
            if (PAGE_NUMBER_LINE.matches(line)) {
                continue
            }
            if (current.isNotEmpty()) {
                current.append(' ')
            }
            current.append(line)
        }
        flushParagraph()

        return paragraphs.joinToString("\n\n")
    }
}
