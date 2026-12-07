package id.tutur.app.ui.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import id.tutur.app.data.HighlightMode
import id.tutur.app.data.ReaderFont
import id.tutur.app.data.ReaderPreferencesRepository
import id.tutur.app.data.ReaderPrefs
import id.tutur.app.data.db.AppDatabase
import id.tutur.app.data.db.BookEntity
import id.tutur.app.data.db.ChapterEntity
import id.tutur.app.tts.AudioPlaybackPipeline
import id.tutur.app.tts.PlaybackStatus
import id.tutur.app.tts.SentenceSegment
import id.tutur.app.tts.TextProcessor
import id.tutur.app.tts.createTtsEngine
import id.tutur.app.ui.theme.TuturThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReaderParagraph(
    val paragraphIndex: Int,
    val text: String,
    val startCharInChapter: Int,
    val segments: List<SentenceSegment>,
)

data class ReaderUiState(
    val isLoading: Boolean = true,
    val book: BookEntity? = null,
    val chapters: List<ChapterEntity> = emptyList(),
    val currentChapterIndex: Int = 0,
    val segments: List<SentenceSegment> = emptyList(),
    val paragraphs: List<ReaderParagraph> = emptyList(),
    val activeSentenceIndex: Int = 0,
    val activeWordIndex: Int = 0,
    val playbackStatus: PlaybackStatus = PlaybackStatus.IDLE,
    val engineName: String = "",
    val errorMessage: String? = null,
    val prefs: ReaderPrefs = ReaderPrefs(),
) {
    val currentChapter: ChapterEntity? get() = chapters.getOrNull(currentChapterIndex)
    val activeParagraphIndex: Int
        get() = paragraphs.indexOfFirst { para ->
            para.segments.any { it.index == activeSentenceIndex }
        }.coerceAtLeast(0)
}

class ReaderViewModel(
    application: Application,
    private val bookId: Long,
) : AndroidViewModel(application) {

    private val bookDao = AppDatabase.getInstance(application).bookDao()
    private val prefsRepo = ReaderPreferencesRepository(application)
    private val pipeline = AudioPlaybackPipeline(
        engine = createTtsEngine(application),
        externalScope = viewModelScope,
    )

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var lastSavedSentence = -1
    private var lastSavedChapter = -1
    private var chapterLoadJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepo.prefs.collect { prefs ->
                _uiState.update { it.copy(prefs = prefs) }
                pipeline.setSpeed(prefs.speechSpeed)
            }
        }

        viewModelScope.launch {
            pipeline.progress.collect { progress ->
                val prev = _uiState.value
                _uiState.update {
                    it.copy(
                        playbackStatus = progress.status,
                        activeSentenceIndex = if (it.segments.isEmpty()) 0 else progress.sentenceIndex.coerceIn(0, it.segments.lastIndex),
                        activeWordIndex = progress.wordIndex,
                        engineName = progress.engineName,
                        errorMessage = progress.errorMessage,
                    )
                }

                if (progress.status == PlaybackStatus.PLAYING || progress.status == PlaybackStatus.COMPLETED) {
                    persistProgressIfChanged(prev.currentChapterIndex, progress.sentenceIndex)
                }

                // Auto-advance to the next chapter when the current chapter finishes playing
                if (progress.status == PlaybackStatus.COMPLETED &&
                    prev.playbackStatus != PlaybackStatus.COMPLETED &&
                    prev.currentChapterIndex + 1 < prev.chapters.size
                ) {
                    loadChapterAt(prev.currentChapterIndex + 1, startSentence = 0, autoPlay = true)
                }
            }
        }

        loadBook()
    }

    private fun loadBook() {
        viewModelScope.launch {
            val (book, chapters) = withContext(Dispatchers.IO) {
                bookDao.getBookById(bookId) to bookDao.getChaptersForBook(bookId)
            }
            if (book == null || chapters.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Buku tidak ditemukan.",
                    )
                }
                return@launch
            }

            val initialChapter = book.lastChapterIndex.coerceIn(0, chapters.lastIndex)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    book = book,
                    chapters = chapters,
                )
            }
            loadChapterAt(initialChapter, startSentence = book.lastSentenceIndex, autoPlay = false)
        }
    }

    private fun loadChapterAt(chapterIndex: Int, startSentence: Int, autoPlay: Boolean) {
        val chapters = _uiState.value.chapters
        if (chapters.isEmpty()) return
        val safeChapter = chapterIndex.coerceIn(0, chapters.lastIndex)
        val chapter = chapters[safeChapter]

        chapterLoadJob?.cancel()
        chapterLoadJob = viewModelScope.launch {
            val (segments, paragraphs) = withContext(Dispatchers.Default) {
                val segs = TextProcessor.chunkChapter(chapter.contentText)
                segs to groupSegmentsIntoParagraphs(chapter.contentText, segs)
            }
            pipeline.loadSegments(segments)
            val safeSentence = if (segments.isEmpty()) 0 else startSentence.coerceIn(0, segments.lastIndex)

            _uiState.update {
                it.copy(
                    currentChapterIndex = safeChapter,
                    segments = segments,
                    paragraphs = paragraphs,
                    activeSentenceIndex = safeSentence,
                    activeWordIndex = 0,
                    errorMessage = null,
                )
            }

            persistProgressIfChanged(safeChapter, safeSentence)
            if (autoPlay && segments.isNotEmpty()) {
                pipeline.playFrom(safeSentence)
            }
        }
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (state.segments.isEmpty()) return
        when (state.playbackStatus) {
            PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING -> pipeline.pause()
            PlaybackStatus.PAUSED -> pipeline.resume()
            PlaybackStatus.IDLE, PlaybackStatus.COMPLETED, PlaybackStatus.ERROR -> {
                val startIdx = if (state.playbackStatus == PlaybackStatus.COMPLETED) 0 else state.activeSentenceIndex
                pipeline.playFrom(startIdx)
            }
        }
    }

    fun jumpToSentence(sentenceIndex: Int, autoPlay: Boolean = true) {
        val state = _uiState.value
        if (state.segments.isEmpty()) return
        val clamped = sentenceIndex.coerceIn(0, state.segments.lastIndex)
        _uiState.update { it.copy(activeSentenceIndex = clamped, activeWordIndex = 0) }
        persistProgressIfChanged(state.currentChapterIndex, clamped)
        if (autoPlay || state.playbackStatus == PlaybackStatus.PLAYING || state.playbackStatus == PlaybackStatus.BUFFERING) {
            pipeline.playFrom(clamped)
        } else if (state.playbackStatus == PlaybackStatus.PAUSED) {
            pipeline.stop()
        }
    }

    fun previousSentence() {
        val state = _uiState.value
        if (state.activeSentenceIndex > 0) {
            jumpToSentence(state.activeSentenceIndex - 1, autoPlay = state.playbackStatus == PlaybackStatus.PLAYING)
        } else if (state.currentChapterIndex > 0) {
            loadChapterAt(
                chapterIndex = state.currentChapterIndex - 1,
                startSentence = 0,
                autoPlay = state.playbackStatus == PlaybackStatus.PLAYING,
            )
        }
    }

    fun nextSentence() {
        val state = _uiState.value
        if (state.activeSentenceIndex + 1 < state.segments.size) {
            jumpToSentence(state.activeSentenceIndex + 1, autoPlay = state.playbackStatus == PlaybackStatus.PLAYING)
        } else if (state.currentChapterIndex + 1 < state.chapters.size) {
            loadChapterAt(
                chapterIndex = state.currentChapterIndex + 1,
                startSentence = 0,
                autoPlay = state.playbackStatus == PlaybackStatus.PLAYING,
            )
        }
    }

    fun selectChapter(chapterIndex: Int) {
        val wasPlaying = _uiState.value.playbackStatus == PlaybackStatus.PLAYING
        loadChapterAt(chapterIndex, startSentence = 0, autoPlay = wasPlaying)
    }

    fun setSpeed(speed: Float) {
        val clamped = ReaderPrefs.clampSpeed(speed)
        pipeline.setSpeed(clamped)
        viewModelScope.launch { prefsRepo.setSpeechSpeed(clamped) }
    }

    fun setThemeMode(mode: TuturThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setFontSizeSp(sizeSp: Int) {
        viewModelScope.launch { prefsRepo.setFontSizeSp(sizeSp) }
    }

    fun setFont(font: ReaderFont) {
        viewModelScope.launch { prefsRepo.setFont(font) }
    }

    fun setHighlightMode(mode: HighlightMode) {
        viewModelScope.launch { prefsRepo.setHighlightMode(mode) }
    }

    private fun persistProgressIfChanged(chapterIndex: Int, sentenceIndex: Int) {
        if (chapterIndex == lastSavedChapter && sentenceIndex == lastSavedSentence) return
        val state = _uiState.value
        if (state.book == null || state.chapters.isEmpty()) return

        lastSavedChapter = chapterIndex
        lastSavedSentence = sentenceIndex
        val percent = computeBookProgressPercent(
            chapterIndex = chapterIndex,
            totalChapters = state.chapters.size,
            sentenceIndex = sentenceIndex,
            totalSentences = state.segments.size,
        )
        viewModelScope.launch(Dispatchers.IO) {
            bookDao.updateReadingProgress(
                bookId = bookId,
                chapterIndex = chapterIndex,
                sentenceIndex = sentenceIndex,
                progressPercent = percent,
                timestamp = System.currentTimeMillis(),
            )
        }
    }

    override fun onCleared() {
        pipeline.release()
        super.onCleared()
    }

    companion object {
        fun factory(application: Application, bookId: Long): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ReaderViewModel(application, bookId) as T
            }
    }
}

internal fun groupSegmentsIntoParagraphs(
    chapterText: String,
    segments: List<SentenceSegment>,
): List<ReaderParagraph> {
    if (segments.isEmpty()) return emptyList()
    val result = mutableListOf<ReaderParagraph>()
    val current = mutableListOf<SentenceSegment>()

    for (seg in segments) {
        current += seg
        if (seg.isParagraphEnd) {
            val start = current.first().startChar.coerceIn(0, chapterText.length)
            val end = current.last().endChar.coerceIn(start, chapterText.length)
            result += ReaderParagraph(
                paragraphIndex = result.size,
                text = chapterText.substring(start, end),
                startCharInChapter = start,
                segments = current.toList(),
            )
            current.clear()
        }
    }
    if (current.isNotEmpty()) {
        val start = current.first().startChar.coerceIn(0, chapterText.length)
        val end = current.last().endChar.coerceIn(start, chapterText.length)
        result += ReaderParagraph(
            paragraphIndex = result.size,
            text = chapterText.substring(start, end),
            startCharInChapter = start,
            segments = current.toList(),
        )
    }
    return result
}

internal fun computeBookProgressPercent(
    chapterIndex: Int,
    totalChapters: Int,
    sentenceIndex: Int,
    totalSentences: Int,
): Int {
    if (totalChapters <= 0) return 0
    val safeChapter = chapterIndex.coerceIn(0, totalChapters - 1)
    val chapterFrac = if (totalSentences <= 1) {
        1f
    } else {
        (sentenceIndex.coerceIn(0, totalSentences - 1).toFloat() / (totalSentences - 1).toFloat())
    }
    val overall = (safeChapter + chapterFrac) / totalChapters.toFloat()
    return (overall * 100f).toInt().coerceIn(0, 100)
}
