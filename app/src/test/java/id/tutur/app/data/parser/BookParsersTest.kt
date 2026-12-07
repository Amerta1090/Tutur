package id.tutur.app.data.parser

import id.tutur.app.data.BookImporter
import id.tutur.app.data.SampleBookSeeder
import id.tutur.app.ui.library.extractInitials
import id.tutur.app.ui.library.formatRemainingTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BookParsersTest {

    @Test
    fun txtParserNormalizesBomAndParagraphs() {
        val raw = "\uFEFFParagraf pertama\r\nbaris lanjutan.\r\n\r\n\r\n  Paragraf kedua di sini.  \n"
        val parsed = TxtParser.parse(
            ByteArrayInputStream(raw.toByteArray(StandardCharsets.UTF_8)),
            "catatan_senja.txt",
        )

        assertEquals("catatan senja", parsed.title)
        assertEquals("TXT", parsed.format)
        assertEquals(1, parsed.chapters.size)
        assertEquals(
            "Paragraf pertama baris lanjutan.\n\nParagraf kedua di sini.",
            parsed.chapters.first().contentText,
        )
    }

    @Test
    fun txtParserRejectsEmptyInput() {
        try {
            TxtParser.parse(ByteArrayInputStream("   \n\t  ".toByteArray()), "kosong.txt")
            fail("Expected BookParseException for blank TXT")
        } catch (e: BookParseException) {
            assertTrue(e.message!!.contains("kosong", ignoreCase = true))
        }
    }

    @Test
    fun txtParserRejectsOversizedInput() {
        try {
            val payload = "A".repeat(256).toByteArray(StandardCharsets.UTF_8)
            TxtParser.parse(ByteArrayInputStream(payload), "besar.txt", maxBytes = 128)
            fail("Expected BookParseException for oversized TXT")
        } catch (e: BookParseException) {
            assertTrue(e.message!!.contains("terlalu besar", ignoreCase = true))
        }
    }

    @Test
    fun epubParserExtractsMetadataAndSpineChaptersInOrder() {
        val epubBytes = buildMinimalEpub(
            title = "Senja di Pelabuhan",
            author = "Nadia Laras",
            chapters = listOf(
                "ch1.xhtml" to "<html><head><title>Satu</title><style>p{color:red}</style></head><body><h1>Bab 1</h1><p>Halo dunia.</p><script>alert(1)</script></body></html>",
                "ch2.xhtml" to "<html><body><h2>Bab 2</h2><p>Paragraf lanjutan.</p></body></html>",
            ),
        )

        val parsed = EpubParser.parse(ByteArrayInputStream(epubBytes), "fallback.epub")

        assertEquals("Senja di Pelabuhan", parsed.title)
        assertEquals("Nadia Laras", parsed.author)
        assertEquals("EPUB", parsed.format)
        assertEquals(2, parsed.chapters.size)
        assertEquals("Bab 1", parsed.chapters[0].title)
        assertTrue(parsed.chapters[0].contentText.contains("Halo dunia."))
        assertFalse(parsed.chapters[0].contentText.contains("alert"))
        assertEquals("Bab 2", parsed.chapters[1].title)
        assertTrue(parsed.chapters[1].contentText.contains("Paragraf lanjutan."))
    }

    @Test
    fun epubParserRejectsCorruptStream() {
        try {
            EpubParser.parse(ByteArrayInputStream("bukan file zip epub".toByteArray()), "rusak.epub")
            fail("Expected BookParseException for corrupt EPUB")
        } catch (_: BookParseException) {
            // Expected
        }
    }

    @Test
    fun pdfCleanTextFixesHyphenationAndPageNumbers() {
        val raw = """
            Halaman 1

            Raka sedang mem-
            baca buku saku di per-
            on tiga.

            - 12 -

            Paragraf baru ber-
            lanjut tanpa masalah.
            13
        """.trimIndent()

        val cleaned = PdfParser.cleanPdfText(raw)

        assertEquals(
            "Raka sedang membaca buku saku di peron tiga.\n\nParagraf baru berlanjut tanpa masalah.",
            cleaned,
        )
    }

    @Test
    fun pdfParserRejectsCorruptStream() {
        try {
            PdfParser.parse(ByteArrayInputStream("not-a-pdf".toByteArray()), "rusak.pdf")
            fail("Expected BookParseException for corrupt PDF")
        } catch (_: BookParseException) {
            // Expected
        }
    }

    @Test
    fun formatDetectionAndLibraryHelpersWork() {
        assertEquals("EPUB", BookImporter.detectFormat("novel.epub", "application/octet-stream"))
        assertEquals("PDF", BookImporter.detectFormat("doc", "application/pdf"))
        assertEquals("TXT", BookImporter.detectFormat("notes.txt", "text/plain"))
        assertNull(BookImporter.detectFormat("photo.png", "image/png"))

        assertEquals("LK", extractInitials("Lampu Kecil di Ujung Stasiun"))
        assertEquals("TU", extractInitials("Tutur"))
        assertEquals("Sisa ~2 mnt", formatRemainingTime(wordCount = 330, progressPercent = 0))
        assertEquals("Sisa ~1 jam 15 mnt", formatRemainingTime(wordCount = 12375, progressPercent = 0))
        assertEquals("Selesai dibaca", formatRemainingTime(wordCount = 500, progressPercent = 100))

        val sample = SampleBookSeeder.buildSampleBook()
        assertEquals(2, sample.chapters.size)
        val words = countWords(sample.chapters)
        assertTrue("Sample book should have ~300-500 words, got $words", words in 280..550)
    }

    private fun buildMinimalEpub(
        title: String,
        author: String,
        chapters: List<Pair<String, String>>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            fun add(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            add(
                "META-INF/container.xml",
                """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent(),
            )

            val manifestItems = chapters.mapIndexed { i, (name, _) ->
                """<item id="ch$i" href="$name" media-type="application/xhtml+xml"/>"""
            }.joinToString("\n")
            val spineItems = chapters.indices.joinToString("\n") { i ->
                """<itemref idref="ch$i"/>"""
            }

            add(
                "OEBPS/content.opf",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>$title</dc:title>
                    <dc:creator>$author</dc:creator>
                  </metadata>
                  <manifest>$manifestItems</manifest>
                  <spine>$spineItems</spine>
                </package>
                """.trimIndent(),
            )

            chapters.forEach { (name, html) ->
                add("OEBPS/$name", html)
            }
        }
        return out.toByteArray()
    }
}
