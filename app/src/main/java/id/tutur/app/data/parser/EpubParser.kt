package id.tutur.app.data.parser

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

object EpubParser {
    private const val MAX_ENTRY_BYTES = 10 * 1024 * 1024 // 10 MB per text entry
    private const val MAX_TOTAL_BYTES = 50 * 1024 * 1024 // 50 MB total buffered text
    private val TEXT_EXTENSIONS = setOf("xml", "opf", "xhtml", "html", "htm", "ncx")

    fun parse(inputStream: InputStream, fallbackTitle: String): ParsedBook {
        val entries = readTextEntries(inputStream)
        if (entries.isEmpty()) {
            throw BookParseException("File EPUB rusak atau tidak berisi konten yang valid.")
        }

        val opfPath = findOpfPath(entries)
            ?: throw BookParseException("Struktur EPUB tidak valid (content.opf tidak ditemukan).")
        val opfXml = entries[opfPath]?.toString(StandardCharsets.UTF_8)
            ?: throw BookParseException("Berkas metadata EPUB tidak dapat dibaca.")

        val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())
        val title = opfDoc.selectFirst("dc|title, title")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cleanFallbackTitle(fallbackTitle)
        val author = opfDoc.selectFirst("dc|creator, creator")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: "Penulis Tidak Diketahui"

        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
        val manifest = mutableMapOf<String, String>()
        for (item in opfDoc.select("manifest > item")) {
            val id = item.attr("id").trim()
            val href = item.attr("href").trim()
            if (id.isNotEmpty() && href.isNotEmpty()) {
                manifest[id] = resolvePath(opfDir, href)
            }
        }

        val spinePaths = opfDoc.select("spine > itemref")
            .mapNotNull { manifest[it.attr("idref").trim()] }
            .ifEmpty {
                manifest.values.filter { path ->
                    val ext = path.substringAfterLast('.', "").lowercase()
                    ext == "xhtml" || ext == "html" || ext == "htm"
                }
            }

        val lowerLookup = entries.entries.associate { it.key.lowercase() to it.value }
        val chapters = mutableListOf<ParsedChapter>()

        spinePaths.forEach { path ->
            val bytes = entries[path] ?: lowerLookup[path.lowercase()] ?: return@forEach
            val html = bytes.toString(StandardCharsets.UTF_8)
            val extracted = extractChapterFromHtml(html, chapters.size + 1)
            if (extracted != null) {
                chapters.add(extracted)
            }
        }

        if (chapters.isEmpty()) {
            throw BookParseException("Tidak ditemukan teks bacaan di dalam file EPUB ini.")
        }

        return ParsedBook(
            title = title,
            author = author,
            format = "EPUB",
            chapters = chapters,
        )
    }

    private fun readTextEntries(inputStream: InputStream): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        var totalRead = 0
        try {
            ZipInputStream(inputStream).use { zis ->
                val buffer = ByteArray(8192)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.trimStart('/')
                    if (!entry.isDirectory && shouldKeepEntry(name)) {
                        val out = ByteArrayOutputStream()
                        var entryRead = 0
                        while (true) {
                            val n = zis.read(buffer)
                            if (n <= 0) break
                            entryRead += n
                            totalRead += n
                            if (entryRead > MAX_ENTRY_BYTES || totalRead > MAX_TOTAL_BYTES) {
                                throw BookParseException("Ukuran konten EPUB terlalu besar untuk diproses.")
                            }
                            out.write(buffer, 0, n)
                        }
                        result[name] = out.toByteArray()
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: BookParseException) {
            throw e
        } catch (e: Exception) {
            throw BookParseException("File EPUB rusak atau bukan arsip EPUB yang valid.", e)
        }
        return result
    }

    private fun shouldKeepEntry(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in TEXT_EXTENSIONS
    }

    private fun findOpfPath(entries: Map<String, ByteArray>): String? {
        val containerBytes = entries["META-INF/container.xml"]
            ?: entries.entries.firstOrNull { it.key.equals("META-INF/container.xml", ignoreCase = true) }?.value
        if (containerBytes != null) {
            val doc = Jsoup.parse(containerBytes.toString(StandardCharsets.UTF_8), "", Parser.xmlParser())
            val fullPath = doc.selectFirst("rootfile")?.attr("full-path")?.trim()?.trimStart('/')
            if (!fullPath.isNullOrEmpty()) {
                return entries.keys.firstOrNull { it.equals(fullPath, ignoreCase = true) } ?: fullPath
            }
        }
        return entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
    }

    private fun resolvePath(baseDir: String, rawHref: String): String {
        val withoutFragment = rawHref.substringBefore('#')
        val decoded = try {
            URLDecoder.decode(withoutFragment.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            withoutFragment
        }
        val combined = if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
        val stack = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(segment)
            }
        }
        return stack.joinToString("/")
    }

    private fun extractChapterFromHtml(html: String, chapterNumber: Int): ParsedChapter? {
        val doc = Jsoup.parse(html)
        doc.select("script, style, nav, svg").remove()

        val heading = doc.selectFirst("h1, h2, h3")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: doc.title().trim().takeIf { it.isNotBlank() }
            ?: "Bab $chapterNumber"

        val body = doc.body() ?: return null
        val blocks = body.select("h1, h2, h3, h4, p, li, blockquote")
            .filter { el -> el.select("h1, h2, h3, h4, p, li, blockquote").size == 1 }
            .map { it.text().trim() }
            .filter { it.isNotBlank() }

        val content = if (blocks.isNotEmpty()) {
            blocks.joinToString("\n\n")
        } else {
            body.text().trim()
        }

        if (content.isBlank()) return null
        return ParsedChapter(title = heading, contentText = content)
    }
}
