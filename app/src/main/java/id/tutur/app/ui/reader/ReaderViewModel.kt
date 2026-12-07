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
import id.tutur.app.service.SleepTimerPreset
import id.tutur.app.service.SleepTimerState
import id.tutur.app.service.TtsPlaybackService
import id.tutur.app.tts.PlaybackStatus
import id.tutur.app.tts.SentenceSegment
import id.tutur.app.tts.TextProcessor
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
    val sleepTimer: SleepTimerState = SleepTimerState(),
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

    private val appContext = application.applicationContext
    private val bookDao = AppDatabase.getInstance(appContext).bookDao()
    private val prefsRepo = ReaderPreferencesRepository(appContext)

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var lastSavedSentence = -1
    private var lastSavedChapter = -1
    private var chapterLoadJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepo.prefs.collect { prefs ->
                _uiState.update { it.copy(prefs = prefs) }
                if (TtsPlaybackService.session.value.bookId == bookId) {
                    TtsPlaybackService.setSpeed(prefs.speechSpeed)
                }
            }
        }

        viewModelScope.launch {
            TtsPlaybackService.session.collect { session ->
                val state = _uiState.value
                if (session.bookId == bookId) {
                    if (state.chapters.isNotEmpty() &&
                        session.chapterIndex != state.currentChapterIndex &&
                        session.chapterIndex in state.chapters.indices
                    ) {
                        loadChapterAt(
                            chapterIndex = session.chapterIndex,
                            startSentence = session.sentenceIndex,
                            autoPlay = false,
                        )
                    }
                    _uiState.update {
                        val clampedSentence = if (it.segments.isEmpty()) {
                            session.sentenceIndex
                        } else {
                            session.sentenceIndex.coerceIn(0, it.segments.lastIndex)
                        }
                        it.copy(
                            playbackStatus = session.status,
                            activeSentenceIndex = if (session.chapterIndex == it.currentChapterIndex) clampedSentence else it.activeSentenceIndex,
                            activeWordIndex = if (session.chapterIndex == it.currentChapterIndex) session.wordIndex else 0,
                            engineName = session.engineName,
                            errorMessage = session.errorMessage,
                            sleepTimer = session.sleepTimer,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            playbackStatus = PlaybackStatus.IDLE,
                            sleepTimer = if (session.bookId == null) session.sleepTimer else SleepTimerState(),
                        )
                    }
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

            val activeSession = TtsPlaybackService.session.value
            val isThisBookInService = activeSession.bookId == bookId
            val initialChapter = (if (isThisBookInService) activeSession.chapterIndex else book.lastChapterIndex)
                .coerceIn(0, chapters.lastIndex)
            val initialSentence = if (isThisBookInService) activeSession.sentenceIndex else book.lastSentenceIndex

            _uiState.update {
                it.copy(
                    isLoading = false,
                    book = book,
                    chapters = chapters,
                    playbackStatus = if (isThisBookInService) activeSession.status else PlaybackStatus.IDLE,
                    engineName = if (isThisBookInService) activeSession.engineName else "",
                    sleepTimer = if (isThisBookInService || activeSession.bookId == null) activeSession.sleepTimer else SleepTimerState(),
                )
            }
            loadChapterAt(initialChapter, startSentence = initialSentence, autoPlay = false)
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
                TtsPlaybackService.play(
                    context = appContext,
                    bookId = bookId,
                    chapterIndex = safeChapter,
                    sentenceIndex = safeSentence,
                    speed = _uiState.value.prefs.speechSpeed,
                )
            }
        }
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (state.segments.isEmpty()) return
        val session = TtsPlaybackService.session.value
        val sameBookAndChapter = session.bookId == bookId && session.chapterIndex == state.currentChapterIndex

        if (sameBookAndChapter) {
            when (session.status) {
                PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING -> TtsPlaybackService.pause(appContext)
                PlaybackStatus.PAUSED -> TtsPlaybackService.resume(appContext)
                PlaybackStatus.IDLE, PlaybackStatus.COMPLETED, PlaybackStatus.ERROR -> {
                    val startIdx = if (session.status == PlaybackStatus.COMPLETED) 0 else state.activeSentenceIndex
                    TtsPlaybackService.play(appContext, bookId, state.currentChapterIndex, startIdx, state.prefs.speechSpeed)
                }
            }
        } else {
            TtsPlaybackService.play(
                context = appContext,
                bookId = bookId,
                chapterIndex = state.currentChapterIndex,
                sentenceIndex = state.activeSentenceIndex,
                speed = state.prefs.speechSpeed,
            )
        }
    }

    fun jumpToSentence(sentenceIndex: Int, autoPlay: Boolean = true) {
        val state = _uiState.value
        if (state.segments.isEmpty()) return
        val clamped = sentenceIndex.coerceIn(0, state.segments.lastIndex)
        _uiState.update { it.copy(activeSentenceIndex = clamped, activeWordIndex = 0) }
        persistProgressIfChanged(state.currentChapterIndex, clamped)

        val isPlayingThisBook = state.playbackStatus == PlaybackStatus.PLAYING ||
            state.playbackStatus == PlaybackStatus.BUFFERING
        if (autoPlay || isPlayingThisBook) {
            TtsPlaybackService.play(
                context = appContext,
                bookId = bookId,
                chapterIndex = state.currentChapterIndex,
                sentenceIndex = clamped,
                speed = state.prefs.speechSpeed,
            )
        } else if (TtsPlaybackService.session.value.bookId == bookId &&
            state.playbackStatus == PlaybackStatus.PAUSED
        ) {
            TtsPlaybackService.stop(appContext)
        }
    }

    fun previousSentence() {
        val state = _uiState.value
        val keepPlaying = state.playbackStatus == PlaybackStatus.PLAYING ||
            state.playbackStatus == PlaybackStatus.BUFFERING
        if (state.activeSentenceIndex > 0) {
            jumpToSentence(state.activeSentenceIndex - 1, autoPlay = keepPlaying)
        } else if (state.currentChapterIndex > 0) {
            loadChapterAt(
                chapterIndex = state.currentChapterIndex - 1,
                startSentence = 0,
                autoPlay = keepPlaying,
            )
        }
    }

    fun nextSentence() {
        val state = _uiState.value
        val keepPlaying = state.playbackStatus == PlaybackStatus.PLAYING ||
            state.playbackStatus == PlaybackStatus.BUFFERING
        if (state.activeSentenceIndex + 1 < state.segments.size) {
            jumpToSentence(state.activeSentenceIndex + 1, autoPlay = keepPlaying)
        } else if (state.currentChapterIndex + 1 < state.chapters.size) {
            loadChapterAt(
                chapterIndex = state.currentChapterIndex + 1,
                startSentence = 0,
                autoPlay = keepPlaying,
            )
        }
    }

    fun selectChapter(chapterIndex: Int) {
        val wasPlaying = _uiState.value.playbackStatus == PlaybackStatus.PLAYING ||
            _uiState.value.playbackStatus == PlaybackStatus.BUFFERING
        loadChapterAt(chapterIndex, startSentence = 0, autoPlay = wasPlaying)
    }

    fun setSpeed(speed: Float) {
        val clamped = ReaderPrefs.clampSpeed(speed)
        TtsPlaybackService.setSpeed(clamped)
        viewModelScope.launch { prefsRepo.setSpeechSpeed(clamped) }
    }

    fun setSleepTimer(preset: SleepTimerPreset) {
        TtsPlaybackService.setSleepTimer(preset)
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
