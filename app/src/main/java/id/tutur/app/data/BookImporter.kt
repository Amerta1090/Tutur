package id.tutur.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import id.tutur.app.data.db.BookDao
import id.tutur.app.data.db.BookEntity
import id.tutur.app.data.db.ChapterEntity
import id.tutur.app.data.parser.BookParseException
import id.tutur.app.data.parser.EpubParser
import id.tutur.app.data.parser.ParsedBook
import id.tutur.app.data.parser.PdfParser
import id.tutur.app.data.parser.TxtParser
import id.tutur.app.data.parser.countWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class BookImporter(
    private val context: Context,
    private val bookDao: BookDao,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("tutur_prefs", Context.MODE_PRIVATE)

    suspend fun seedSampleIfFirstRun() = withContext(Dispatchers.IO) {
        if (!prefs.getBoolean(KEY_SAMPLE_SEEDED, false) && bookDao.countBooks() == 0) {
            saveParsedBook(SampleBookSeeder.buildSampleBook())
            prefs.edit().putBoolean(KEY_SAMPLE_SEEDED, true).apply()
        }
    }

    suspend fun seedSampleNow(): String = withContext(Dispatchers.IO) {
        val sample = SampleBookSeeder.buildSampleBook()
        saveParsedBook(sample)
        prefs.edit().putBoolean(KEY_SAMPLE_SEEDED, true).apply()
        sample.title
    }

    suspend fun importFromUri(uri: Uri): ParsedBook = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Buku"
        val mimeType = appContext.contentResolver.getType(uri).orEmpty().lowercase()
        val format = detectFormat(displayName, mimeType)
            ?: throw BookParseException("Format file belum didukung. Pilih TXT, EPUB, atau PDF.")

        val stream = appContext.contentResolver.openInputStream(uri)
            ?: throw BookParseException("Tidak dapat membuka file yang dipilih.")

        val parsed = stream.use { input ->
            when (format) {
                "TXT" -> TxtParser.parse(input, displayName)
                "EPUB" -> EpubParser.parse(input, displayName)
                "PDF" -> {
                    ensurePdfBoxInitialized()
                    PdfParser.parse(input, displayName)
                }
                else -> throw BookParseException("Format tidak didukung.")
            }
        }

        saveParsedBook(parsed)
        parsed
    }

    private suspend fun saveParsedBook(parsed: ParsedBook) {
        val now = System.currentTimeMillis()
        val book = BookEntity(
            title = parsed.title,
            author = parsed.author,
            format = parsed.format,
            totalChapters = parsed.chapters.size,
            wordCount = countWords(parsed.chapters),
            addedAt = now,
            lastReadAt = now,
        )
        val chapters = parsed.chapters.mapIndexed { idx, ch ->
            ChapterEntity(
                bookId = 0,
                index = idx,
                title = ch.title,
                contentText = ch.contentText,
            )
        }
        bookDao.insertBookWithChapters(book, chapters)
    }

    private fun queryDisplayName(uri: Uri): String? =
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

    private fun ensurePdfBoxInitialized() {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(appContext)
        }
    }

    companion object {
        private const val KEY_SAMPLE_SEEDED = "sample_book_seeded"
        private val pdfBoxInitialized = AtomicBoolean(false)

        internal fun detectFormat(displayName: String, mimeType: String): String? {
            val ext = displayName.substringAfterLast('.', "").lowercase()
            return when {
                mimeType == "application/epub+zip" || ext == "epub" -> "EPUB"
                mimeType == "application/pdf" || ext == "pdf" -> "PDF"
                mimeType.startsWith("text/") || ext == "txt" -> "TXT"
                else -> null
            }
        }
    }
}
