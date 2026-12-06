package id.tutur.app.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.tutur.app.data.BookImporter
import id.tutur.app.data.db.AppDatabase
import id.tutur.app.data.db.BookEntity
import id.tutur.app.data.parser.BookParseException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val bookDao = AppDatabase.getInstance(application).bookDao()
    private val importer = BookImporter(application, bookDao)

    val books: StateFlow<List<BookEntity>?> = bookDao.observeBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            importer.seedSampleIfFirstRun()
        }
    }

    fun importBook(uri: Uri) {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val parsed = importer.importFromUri(uri)
                _messages.tryEmit("Berhasil mengimpor \"${parsed.title}\" (${parsed.chapters.size} bab)")
            } catch (e: BookParseException) {
                _messages.tryEmit(e.message ?: "Gagal mengimpor buku.")
            } catch (_: Exception) {
                _messages.tryEmit("Terjadi kesalahan saat mengimpor file.")
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun loadSampleBook() {
        viewModelScope.launch {
            val title = importer.seedSampleNow()
            _messages.tryEmit("Contoh bacaan \"$title\" ditambahkan")
        }
    }

    fun openBook(book: BookEntity) {
        viewModelScope.launch {
            bookDao.touchLastRead(book.id, System.currentTimeMillis())
            _messages.tryEmit("Membuka \"${book.title}\" — layar pembaca hadir di Sprint 04")
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch {
            bookDao.deleteBook(book.id)
            _messages.tryEmit("\"${book.title}\" dihapus dari perpustakaan")
        }
    }
}
