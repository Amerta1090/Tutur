package id.tutur.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.graphics.drawable.Icon
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import id.tutur.app.MainActivity
import id.tutur.app.R
import id.tutur.app.data.ReaderPreferencesRepository
import id.tutur.app.data.ReaderPrefs
import id.tutur.app.data.db.AppDatabase
import id.tutur.app.data.db.BookDao
import id.tutur.app.data.db.BookEntity
import id.tutur.app.data.db.ChapterEntity
import id.tutur.app.tts.AudioPlaybackPipeline
import id.tutur.app.tts.PlaybackStatus
import id.tutur.app.tts.SentenceSegment
import id.tutur.app.tts.TextProcessor
import id.tutur.app.tts.TtsEngine
import id.tutur.app.tts.createTtsEngine
import id.tutur.app.ui.reader.computeBookProgressPercent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class SleepTimerPreset(val label: String, val durationMs: Long?) {
    MIN_10("10 mnt", 10 * 60_000L),
    MIN_15("15 mnt", 15 * 60_000L),
    MIN_30("30 mnt", 30 * 60_000L),
    MIN_60("60 mnt", 60 * 60_000L),
    END_OF_CHAPTER("Akhir Bab", null),
    OFF("Mati", null),
}

data class SleepTimerState(
    val preset: SleepTimerPreset = SleepTimerPreset.OFF,
    val remainingMs: Long = 0L,
) {
    val isActive: Boolean get() = preset != SleepTimerPreset.OFF

    fun formatBadge(): String = when (preset) {
        SleepTimerPreset.OFF -> ""
        SleepTimerPreset.END_OF_CHAPTER -> "Akhir bab"
        else -> formatRemainingMs(remainingMs)
    }

    companion object {
        const val FADE_OUT_MS = 5_000L

        fun computeFadeGain(remainingMs: Long): Float {
            if (remainingMs >= FADE_OUT_MS) return 1.0f
            if (remainingMs <= 0L) return 0.0f
            return (remainingMs.toFloat() / FADE_OUT_MS.toFloat()).coerceIn(0f, 1f)
        }

        fun formatRemainingMs(ms: Long): String {
            val totalSeconds = ((ms.coerceAtLeast(0L) + 999L) / 1000L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            return String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}

data class PlaybackSessionState(
    val bookId: Long? = null,
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val totalChapters: Int = 0,
    val totalSentences: Int = 0,
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val sentenceIndex: Int = 0,
    val wordIndex: Int = 0,
    val speed: Float = 1.0f,
    val engineName: String = "",
    val errorMessage: String? = null,
    val sleepTimer: SleepTimerState = SleepTimerState(),
)

class TtsPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var bookDao: BookDao
    private lateinit var prefsRepo: ReaderPreferencesRepository
    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var mediaSession: MediaSession
    private lateinit var audioFocusRequest: AudioFocusRequest

    private var engine: TtsEngine? = null
    private var pipeline: AudioPlaybackPipeline? = null
    private var pipelineCollectJob: Job? = null
    private var loadAndPlayJob: Job? = null
    private var debouncedSaveJob: Job? = null
    private var idleReleaseJob: Job? = null
    private var sleepTimerJob: Job? = null

    private var loadedBook: BookEntity? = null
    private var loadedChapters: List<ChapterEntity> = emptyList()
    private var loadedChapterIndex: Int = -1
    private var loadedSegments: List<SentenceSegment> = emptyList()
    private var currentSpeed: Float = 1.0f
    @Volatile
    private var preferSystemTts: Boolean = false

    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var isDucked = false
    private var noisyReceiverRegistered = false
    private var isForeground = false
    private var lastSavedBookId = -1L
    private var lastSavedChapter = -1
    private var lastSavedSentence = -1

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                resumeOnFocusGain = false
                handlePause(abandonFocus = true)
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                isDucked = false
                handlePause(abandonFocus = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                resumeOnFocusGain = isCurrentlyActive()
                isDucked = false
                handlePause(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                applyEffectiveVolume()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                isDucked = false
                applyEffectiveVolume()
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    handleResumeOrPlay()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        bookDao = AppDatabase.getInstance(applicationContext).bookDao()
        prefsRepo = ReaderPreferencesRepository(applicationContext)
        audioManager = getSystemService(AudioManager::class.java)
        notificationManager = getSystemService(NotificationManager::class.java)

        createNotificationChannel()
        audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()

        mediaSession = MediaSession(this, "TuturPlaybackSession").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = handleResumeOrPlay()
                    override fun onPause() {
                        resumeOnFocusGain = false
                        handlePause(abandonFocus = false)
                    }
                    override fun onSkipToNext() = handleNextSentence()
                    override fun onSkipToPrevious() = handlePreviousSentence()
                    override fun onStop() = handleStop()
                },
            )
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(EXTRA_START_FOREGROUND, false) == true) {
            promoteToForeground()
        }

        when (intent?.action) {
            ACTION_PLAY -> {
                val bookId = intent.getLongExtra(EXTRA_BOOK_ID, -1L)
                val chapterIndex = intent.getIntExtra(EXTRA_CHAPTER_INDEX, 0)
                val sentenceIndex = intent.getIntExtra(EXTRA_SENTENCE_INDEX, 0)
                val speed = intent.getFloatExtra(EXTRA_SPEED, currentSpeed)
                if (bookId > 0L) {
                    handlePlayBook(bookId, chapterIndex, sentenceIndex, speed)
                }
            }
            ACTION_PAUSE -> {
                resumeOnFocusGain = false
                handlePause(abandonFocus = false)
            }
            ACTION_RESUME -> handleResumeOrPlay()
            ACTION_TOGGLE_PLAY_PAUSE -> handleTogglePlayPause()
            ACTION_PREV -> handlePreviousSentence()
            ACTION_NEXT -> handleNextSentence()
            ACTION_STOP -> handleStop()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        flushProgressBeforeShutdown()
        sleepTimerJob?.cancel()
        idleReleaseJob?.cancel()
        loadAndPlayJob?.cancel()
        debouncedSaveJob?.cancel()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        releasePipelineAndEngine()
        mediaSession.isActive = false
        mediaSession.release()
        serviceScope.cancel()
        if (activeInstance === this) {
            activeInstance = null
        }
        _session.update {
            it.copy(
                status = PlaybackStatus.IDLE,
                sleepTimer = SleepTimerState(),
            )
        }
        super.onDestroy()
    }

    internal fun handlePlayBook(
        bookId: Long,
        chapterIndex: Int,
        sentenceIndex: Int,
        speed: Float,
    ) {
        val clampedSpeed = ReaderPrefs.clampSpeed(speed)
        currentSpeed = clampedSpeed
        cancelIdleRelease()

        // Save previous book's position before switching books
        val prevBook = loadedBook
        if (prevBook != null && prevBook.id != bookId && loadedChapterIndex >= 0) {
            flushSaveProgress(prevBook.id, loadedChapterIndex, _session.value.sentenceIndex)
        }

        loadAndPlayJob?.cancel()
        loadAndPlayJob = serviceScope.launch {
            val needBookReload = loadedBook?.id != bookId || loadedChapters.isEmpty()
            if (needBookReload) {
                val (book, chapters) = withContext(Dispatchers.IO) {
                    bookDao.getBookById(bookId) to bookDao.getChaptersForBook(bookId)
                }
                if (book == null || chapters.isEmpty()) {
                    _session.update { it.copy(status = PlaybackStatus.ERROR, errorMessage = "Buku tidak ditemukan.") }
                    return@launch
                }
                loadedBook = book
                loadedChapters = chapters
                loadedChapterIndex = -1
                loadedSegments = emptyList()
            }

            val book = loadedBook ?: return@launch
            val safeChapter = chapterIndex.coerceIn(0, loadedChapters.lastIndex)
            val chapter = loadedChapters[safeChapter]

            preferSystemTts = runCatching { prefsRepo.prefs.first().preferSystemTts }.getOrDefault(preferSystemTts)
            val activePipeline = ensurePipeline()
            activePipeline.setSpeed(clampedSpeed)

            val needChapterReload = loadedChapterIndex != safeChapter || loadedSegments.isEmpty()
            if (needChapterReload) {
                val segs = withContext(Dispatchers.Default) {
                    TextProcessor.chunkChapter(chapter.contentText)
                }
                loadedChapterIndex = safeChapter
                loadedSegments = segs
                activePipeline.loadSegments(segs)
            }

            if (loadedSegments.isEmpty()) return@launch
            val safeSentence = sentenceIndex.coerceIn(0, loadedSegments.lastIndex)

            _session.update {
                it.copy(
                    bookId = book.id,
                    bookTitle = book.title,
                    chapterIndex = safeChapter,
                    chapterTitle = chapter.title,
                    totalChapters = loadedChapters.size,
                    totalSentences = loadedSegments.size,
                    sentenceIndex = safeSentence,
                    wordIndex = 0,
                    speed = clampedSpeed,
                    engineName = engine?.name.orEmpty(),
                    errorMessage = null,
                )
            }

            if (!requestAudioFocus()) {
                _session.update { it.copy(status = PlaybackStatus.PAUSED) }
                demoteForegroundKeepNotification()
                return@launch
            }

            registerNoisyReceiver()
            promoteToForeground()
            val pendingTimer = pendingSleepTimer
            if (pendingTimer != SleepTimerPreset.OFF) {
                pendingSleepTimer = SleepTimerPreset.OFF
                handleSetSleepTimer(pendingTimer)
            }
            applyEffectiveVolume()
            activePipeline.playFrom(safeSentence)
            flushSaveProgress(book.id, safeChapter, safeSentence)
            updateMediaSessionAndNotification()
        }
    }

    internal fun handleTogglePlayPause() {
        when (_session.value.status) {
            PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING -> {
                resumeOnFocusGain = false
                handlePause(abandonFocus = false)
            }
            PlaybackStatus.PAUSED, PlaybackStatus.IDLE, PlaybackStatus.COMPLETED, PlaybackStatus.ERROR -> {
                handleResumeOrPlay()
            }
        }
    }

    internal fun handleResumeOrPlay() {
        val state = _session.value
        val bookId = state.bookId ?: return
        cancelIdleRelease()

        val activePipeline = pipeline
        if (activePipeline != null &&
            state.status == PlaybackStatus.PAUSED &&
            loadedBook?.id == bookId &&
            loadedChapterIndex == state.chapterIndex &&
            loadedSegments.isNotEmpty()
        ) {
            if (!requestAudioFocus()) {
                demoteForegroundKeepNotification()
                return
            }
            registerNoisyReceiver()
            promoteToForeground()
            applyEffectiveVolume()
            activePipeline.resume()
            updateMediaSessionAndNotification()
        } else {
            val startSentence = if (state.status == PlaybackStatus.COMPLETED) 0 else state.sentenceIndex
            handlePlayBook(bookId, state.chapterIndex, startSentence, currentSpeed)
        }
    }

    internal fun handlePause(abandonFocus: Boolean) {
        val current = _session.value
        pipeline?.pause()
        unregisterNoisyReceiver()
        if (abandonFocus) {
            abandonAudioFocus()
        }
        if (current.bookId != null) {
            flushSaveProgress(current.bookId, current.chapterIndex, current.sentenceIndex)
        }
        _session.update {
            if (it.status == PlaybackStatus.PLAYING || it.status == PlaybackStatus.BUFFERING) {
                it.copy(status = PlaybackStatus.PAUSED)
            } else {
                it
            }
        }
        demoteForegroundKeepNotification()
        scheduleIdleRelease()
    }

    internal fun handlePreviousSentence() {
        val state = _session.value
        val bookId = state.bookId ?: return
        val wasActive = isCurrentlyActive()
        when {
            state.sentenceIndex > 0 -> {
                val target = state.sentenceIndex - 1
                if (wasActive) {
                    handlePlayBook(bookId, state.chapterIndex, target, currentSpeed)
                } else {
                    updateIdleSentencePosition(bookId, state.chapterIndex, target)
                }
            }
            state.chapterIndex > 0 -> {
                if (wasActive) {
                    handlePlayBook(bookId, state.chapterIndex - 1, 0, currentSpeed)
                } else {
                    loadChapterPaused(bookId, state.chapterIndex - 1, 0)
                }
            }
        }
    }

    internal fun handleNextSentence() {
        val state = _session.value
        val bookId = state.bookId ?: return
        val wasActive = isCurrentlyActive()
        when {
            state.sentenceIndex + 1 < state.totalSentences -> {
                val target = state.sentenceIndex + 1
                if (wasActive) {
                    handlePlayBook(bookId, state.chapterIndex, target, currentSpeed)
                } else {
                    updateIdleSentencePosition(bookId, state.chapterIndex, target)
                }
            }
            state.chapterIndex + 1 < state.totalChapters -> {
                if (wasActive) {
                    handlePlayBook(bookId, state.chapterIndex + 1, 0, currentSpeed)
                } else {
                    loadChapterPaused(bookId, state.chapterIndex + 1, 0)
                }
            }
        }
    }

    internal fun handleSetSpeed(speed: Float) {
        val clamped = ReaderPrefs.clampSpeed(speed)
        currentSpeed = clamped
        pipeline?.setSpeed(clamped)
        _session.update { it.copy(speed = clamped) }
    }

    internal fun handleSetSleepTimer(preset: SleepTimerPreset) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null

        if (preset == SleepTimerPreset.OFF) {
            _session.update { it.copy(sleepTimer = SleepTimerState()) }
            applyEffectiveVolume()
            updateMediaSessionAndNotification()
            return
        }

        if (preset == SleepTimerPreset.END_OF_CHAPTER) {
            _session.update {
                it.copy(sleepTimer = SleepTimerState(preset = SleepTimerPreset.END_OF_CHAPTER, remainingMs = 0L))
            }
            applyEffectiveVolume()
            updateMediaSessionAndNotification()
            return
        }

        val durationMs = preset.durationMs ?: return
        val deadlineMs = System.currentTimeMillis() + durationMs
        _session.update { it.copy(sleepTimer = SleepTimerState(preset = preset, remainingMs = durationMs)) }
        applyEffectiveVolume()
        updateMediaSessionAndNotification()

        sleepTimerJob = serviceScope.launch {
            var lastNotifiedSecond = -1L
            while (isActive) {
                val remaining = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
                _session.update {
                    it.copy(sleepTimer = SleepTimerState(preset = preset, remainingMs = remaining))
                }
                applyEffectiveVolume()

                if (remaining <= 0L) {
                    resumeOnFocusGain = false
                    handlePause(abandonFocus = true)
                    _session.update { it.copy(sleepTimer = SleepTimerState()) }
                    applyEffectiveVolume()
                    updateMediaSessionAndNotification()
                    break
                }

                // Refresh notification badge at most once every 15s to avoid spamming NotificationManager
                val sec = remaining / 1000L
                if (lastNotifiedSecond < 0L || lastNotifiedSecond - sec >= 15L) {
                    lastNotifiedSecond = sec
                    updateMediaSessionAndNotification()
                }
                val nextDelay = if (remaining <= SleepTimerState.FADE_OUT_MS + 1_000L) {
                    SLEEP_TIMER_FADE_TICK_MS
                } else {
                    SLEEP_TIMER_IDLE_TICK_MS
                }
                delay(nextDelay)
            }
        }
    }

    internal fun handleStop() {
        val current = _session.value
        if (current.bookId != null) {
            flushSaveProgress(current.bookId, current.chapterIndex, current.sentenceIndex)
        }
        resumeOnFocusGain = false
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        loadAndPlayJob?.cancel()
        pipeline?.stop()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        _session.update {
            it.copy(
                status = PlaybackStatus.IDLE,
                sleepTimer = SleepTimerState(),
                errorMessage = null,
            )
        }
        applyEffectiveVolume()
        updateMediaSessionState()
        isForeground = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationManager.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun updateIdleSentencePosition(bookId: Long, chapterIndex: Int, sentenceIndex: Int) {
        pipeline?.stop()
        _session.update {
            it.copy(
                sentenceIndex = sentenceIndex,
                wordIndex = 0,
                status = PlaybackStatus.IDLE,
            )
        }
        flushSaveProgress(bookId, chapterIndex, sentenceIndex)
        updateMediaSessionAndNotification()
    }

    private fun loadChapterPaused(bookId: Long, chapterIndex: Int, sentenceIndex: Int) {
        loadAndPlayJob?.cancel()
        loadAndPlayJob = serviceScope.launch {
            if (loadedBook?.id != bookId || loadedChapters.isEmpty()) return@launch
            val safeChapter = chapterIndex.coerceIn(0, loadedChapters.lastIndex)
            val chapter = loadedChapters[safeChapter]
            val segs = withContext(Dispatchers.Default) { TextProcessor.chunkChapter(chapter.contentText) }
            loadedChapterIndex = safeChapter
            loadedSegments = segs
            pipeline?.loadSegments(segs)
            val safeSentence = if (segs.isEmpty()) 0 else sentenceIndex.coerceIn(0, segs.lastIndex)
            _session.update {
                it.copy(
                    chapterIndex = safeChapter,
                    chapterTitle = chapter.title,
                    totalSentences = segs.size,
                    sentenceIndex = safeSentence,
                    wordIndex = 0,
                    status = PlaybackStatus.IDLE,
                )
            }
            flushSaveProgress(bookId, safeChapter, safeSentence)
            updateMediaSessionAndNotification()
        }
    }

    private fun ensurePipeline(): AudioPlaybackPipeline {
        pipeline?.let { return it }
        val newEngine = engine ?: createTtsEngine(applicationContext, preferSystemTts).also { engine = it }
        val newPipeline = AudioPlaybackPipeline(
            engine = newEngine,
            ownsEngine = false,
            externalScope = serviceScope,
        )
        newPipeline.setSpeed(currentSpeed)
        pipeline = newPipeline

        pipelineCollectJob?.cancel()
        pipelineCollectJob = serviceScope.launch {
            newPipeline.progress.collect { progress ->
                val prev = _session.value
                val clampedSentence = if (loadedSegments.isEmpty()) {
                    0
                } else {
                    progress.sentenceIndex.coerceIn(0, loadedSegments.lastIndex)
                }

                _session.update {
                    it.copy(
                        status = progress.status,
                        sentenceIndex = clampedSentence,
                        wordIndex = progress.wordIndex,
                        speed = progress.speed,
                        engineName = progress.engineName,
                        errorMessage = progress.errorMessage,
                    )
                }

                val bookId = prev.bookId
                if (bookId != null) {
                    when (progress.status) {
                        PlaybackStatus.PLAYING -> {
                            cancelIdleRelease()
                            scheduleDebouncedSave(bookId, prev.chapterIndex, clampedSentence)
                        }
                        PlaybackStatus.PAUSED -> {
                            flushSaveProgress(bookId, prev.chapterIndex, clampedSentence)
                        }
                        PlaybackStatus.COMPLETED -> {
                            flushSaveProgress(bookId, prev.chapterIndex, clampedSentence)
                            onChapterCompleted(bookId, prev.chapterIndex)
                        }
                        PlaybackStatus.ERROR -> {
                            unregisterNoisyReceiver()
                            abandonAudioFocus()
                            demoteForegroundKeepNotification()
                            scheduleIdleRelease()
                        }
                        else -> Unit
                    }
                }

                if (prev.status != progress.status) {
                    updateMediaSessionAndNotification()
                }
            }
        }
        return newPipeline
    }

    private fun onChapterCompleted(bookId: Long, completedChapterIndex: Int) {
        val currentTimer = _session.value.sleepTimer
        if (currentTimer.preset == SleepTimerPreset.END_OF_CHAPTER) {
            sleepTimerJob?.cancel()
            sleepTimerJob = null
            _session.update { it.copy(sleepTimer = SleepTimerState()) }
            unregisterNoisyReceiver()
            abandonAudioFocus()
            demoteForegroundKeepNotification()
            scheduleIdleRelease()
            return
        }

        if (completedChapterIndex + 1 < loadedChapters.size) {
            handlePlayBook(bookId, completedChapterIndex + 1, 0, currentSpeed)
        } else {
            unregisterNoisyReceiver()
            abandonAudioFocus()
            demoteForegroundKeepNotification()
            scheduleIdleRelease()
        }
    }

    internal fun handleReloadEngine() {
        val wasPlaying = isCurrentlyActive()
        val state = _session.value
        val bookId = state.bookId
        releasePipelineAndEngine()
        loadedChapterIndex = -1
        loadedSegments = emptyList()
        if (wasPlaying && bookId != null) {
            handlePlayBook(bookId, state.chapterIndex, state.sentenceIndex, currentSpeed)
        }
    }

    private fun releasePipelineAndEngine() {
        pipelineCollectJob?.cancel()
        pipelineCollectJob = null
        pipeline?.release()
        pipeline = null
        engine?.release()
        engine = null
    }

    private fun scheduleIdleRelease() {
        idleReleaseJob?.cancel()
        idleReleaseJob = serviceScope.launch {
            delay(IDLE_RELEASE_TIMEOUT_MS)
            if (!isCurrentlyActive()) {
                releasePipelineAndEngine()
                isForeground = false
                ServiceCompat.stopForeground(this@TtsPlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                notificationManager.cancel(NOTIFICATION_ID)
                stopSelf()
            }
        }
    }

    private fun cancelIdleRelease() {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
    }

    private fun scheduleDebouncedSave(bookId: Long, chapterIndex: Int, sentenceIndex: Int) {
        if (bookId == lastSavedBookId && chapterIndex == lastSavedChapter && sentenceIndex == lastSavedSentence) return
        debouncedSaveJob?.cancel()
        debouncedSaveJob = serviceScope.launch {
            delay(PROGRESS_SAVE_DEBOUNCE_MS)
            persistProgressToRoom(bookId, chapterIndex, sentenceIndex)
        }
    }

    private fun flushSaveProgress(bookId: Long, chapterIndex: Int, sentenceIndex: Int) {
        debouncedSaveJob?.cancel()
        debouncedSaveJob = null
        serviceScope.launch {
            persistProgressToRoom(bookId, chapterIndex, sentenceIndex)
        }
    }

    private fun flushProgressBeforeShutdown() {
        val state = _session.value
        val bookId = state.bookId ?: return
        val totalChapters = loadedChapters.size.coerceAtLeast(state.totalChapters)
        val totalSentences = loadedSegments.size.coerceAtLeast(state.totalSentences)
        if (totalChapters <= 0) return
        val percent = computeBookProgressPercent(state.chapterIndex, totalChapters, state.sentenceIndex, totalSentences)
        CoroutineScope(Dispatchers.IO).launch {
            withContext(NonCancellable) {
                runCatching {
                    bookDao.updateReadingProgress(
                        bookId = bookId,
                        chapterIndex = state.chapterIndex,
                        sentenceIndex = state.sentenceIndex,
                        progressPercent = percent,
                        timestamp = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    private suspend fun persistProgressToRoom(bookId: Long, chapterIndex: Int, sentenceIndex: Int) {
        if (bookId == lastSavedBookId && chapterIndex == lastSavedChapter && sentenceIndex == lastSavedSentence) return
        val totalChapters = loadedChapters.size.coerceAtLeast(_session.value.totalChapters)
        val totalSentences = loadedSegments.size.coerceAtLeast(_session.value.totalSentences)
        if (totalChapters <= 0) return

        lastSavedBookId = bookId
        lastSavedChapter = chapterIndex
        lastSavedSentence = sentenceIndex
        val percent = computeBookProgressPercent(chapterIndex, totalChapters, sentenceIndex, totalSentences)
        withContext(Dispatchers.IO) {
            bookDao.updateReadingProgress(
                bookId = bookId,
                chapterIndex = chapterIndex,
                sentenceIndex = sentenceIndex,
                progressPercent = percent,
                timestamp = System.currentTimeMillis(),
            )
        }
    }

    private fun applyEffectiveVolume() {
        val timer = _session.value.sleepTimer
        val fadeGain = if (timer.preset.durationMs != null) {
            SleepTimerState.computeFadeGain(timer.remainingMs)
        } else {
            1.0f
        }
        val duckGain = if (isDucked) DUCK_VOLUME else 1.0f
        pipeline?.setVolume(fadeGain * duckGain)
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val res = audioManager.requestAudioFocus(audioFocusRequest)
        hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        hasAudioFocus = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        ContextCompat.registerReceiver(
            this,
            becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun isCurrentlyActive(): Boolean {
        val s = _session.value.status
        return s == PlaybackStatus.PLAYING || s == PlaybackStatus.BUFFERING
    }

    private fun promoteToForeground() {
        updateMediaSessionState()
        val notification = buildNotification()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        isForeground = true
    }

    private fun demoteForegroundKeepNotification() {
        updateMediaSessionState()
        if (isForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            isForeground = false
        }
        if (_session.value.bookId != null) {
            runCatching { notificationManager.notify(NOTIFICATION_ID, buildNotification()) }
        }
    }

    private fun updateMediaSessionAndNotification() {
        updateMediaSessionState()
        if (_session.value.bookId == null) return
        runCatching { notificationManager.notify(NOTIFICATION_ID, buildNotification()) }
    }

    private fun updateMediaSessionState() {
        val state = _session.value
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, state.chapterTitle.ifBlank { state.bookTitle.ifBlank { "Tutur" } })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, state.bookTitle.ifBlank { "Tutur" })
            .build()
        mediaSession.setMetadata(metadata)

        val pbState = when (state.status) {
            PlaybackStatus.PLAYING -> PlaybackState.STATE_PLAYING
            PlaybackStatus.BUFFERING -> PlaybackState.STATE_BUFFERING
            PlaybackStatus.PAUSED -> PlaybackState.STATE_PAUSED
            PlaybackStatus.ERROR -> PlaybackState.STATE_ERROR
            PlaybackStatus.IDLE, PlaybackStatus.COMPLETED -> PlaybackState.STATE_STOPPED
        }
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_STOP

        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(pbState, PlaybackState.PLAYBACK_POSITION_UNKNOWN, state.speed)
                .build(),
        )
    }

    private fun buildNotification(): Notification {
        val state = _session.value
        val isPlaying = state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.BUFFERING

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            state.bookId?.let { putExtra(EXTRA_BOOK_ID, it) }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Sebelumnya",
            servicePendingIntent(ACTION_PREV, REQ_PREV, foreground = false),
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            ),
            if (isPlaying) "Jeda" else "Putar",
            servicePendingIntent(ACTION_TOGGLE_PLAY_PAUSE, REQ_TOGGLE, foreground = !isPlaying),
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Berikutnya",
            servicePendingIntent(ACTION_NEXT, REQ_NEXT, foreground = false),
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Berhenti",
            servicePendingIntent(ACTION_STOP, REQ_STOP, foreground = false),
        ).build()

        val subtitle = buildString {
            append(state.chapterTitle.ifBlank { "Siap dibacakan" })
            val timerBadge = state.sleepTimer.formatBadge()
            if (timerBadge.isNotEmpty()) {
                append(" • 🌙 ")
                append(timerBadge)
            }
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_tutur)
            .setContentTitle(state.bookTitle.ifBlank { getString(R.string.app_name) })
            .setContentText(subtitle)
            .setContentIntent(contentPendingIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int, foreground: Boolean): PendingIntent {
        val intent = Intent(this, TtsPlaybackService::class.java).apply {
            this.action = action
            if (foreground) putExtra(EXTRA_START_FOREGROUND, true)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (foreground) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Pemutaran Audio Buku",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Kontrol pemutaran audio Tutur di latar belakang"
            setShowBadge(false)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "tutur_playback"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_BOOK_ID = "extra_book_id"
        private const val EXTRA_CHAPTER_INDEX = "extra_chapter_index"
        private const val EXTRA_SENTENCE_INDEX = "extra_sentence_index"
        private const val EXTRA_SPEED = "extra_speed"
        private const val EXTRA_START_FOREGROUND = "extra_start_foreground"

        private const val ACTION_PLAY = "id.tutur.app.action.PLAY"
        private const val ACTION_PAUSE = "id.tutur.app.action.PAUSE"
        private const val ACTION_RESUME = "id.tutur.app.action.RESUME"
        private const val ACTION_TOGGLE_PLAY_PAUSE = "id.tutur.app.action.TOGGLE_PLAY_PAUSE"
        private const val ACTION_PREV = "id.tutur.app.action.PREV"
        private const val ACTION_NEXT = "id.tutur.app.action.NEXT"
        private const val ACTION_STOP = "id.tutur.app.action.STOP"

        private const val REQ_OPEN_APP = 10
        private const val REQ_PREV = 11
        private const val REQ_TOGGLE = 12
        private const val REQ_NEXT = 13
        private const val REQ_STOP = 14

        internal const val IDLE_RELEASE_TIMEOUT_MS = 10 * 60 * 1000L
        private const val PROGRESS_SAVE_DEBOUNCE_MS = 800L
        private const val SLEEP_TIMER_IDLE_TICK_MS = 1_000L
        private const val SLEEP_TIMER_FADE_TICK_MS = 200L
        private const val DUCK_VOLUME = 0.25f

        private val _session = MutableStateFlow(PlaybackSessionState())
        val session: StateFlow<PlaybackSessionState> = _session.asStateFlow()

        @Volatile
        private var activeInstance: TtsPlaybackService? = null

        @Volatile
        private var pendingSleepTimer: SleepTimerPreset = SleepTimerPreset.OFF

        fun play(
            context: Context,
            bookId: Long,
            chapterIndex: Int,
            sentenceIndex: Int,
            speed: Float,
        ) {
            val intent = Intent(context.applicationContext, TtsPlaybackService::class.java).apply {
                action = ACTION_PLAY
                putExtra(EXTRA_BOOK_ID, bookId)
                putExtra(EXTRA_CHAPTER_INDEX, chapterIndex)
                putExtra(EXTRA_SENTENCE_INDEX, sentenceIndex)
                putExtra(EXTRA_SPEED, speed)
                putExtra(EXTRA_START_FOREGROUND, true)
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun pause(context: Context) {
            val instance = activeInstance
            if (instance != null) {
                instance.resumeOnFocusGain = false
                instance.handlePause(abandonFocus = false)
            } else {
                val intent = Intent(context.applicationContext, TtsPlaybackService::class.java).apply {
                    action = ACTION_PAUSE
                }
                runCatching { context.applicationContext.startService(intent) }
            }
        }

        fun resume(context: Context) {
            val intent = Intent(context.applicationContext, TtsPlaybackService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_START_FOREGROUND, true)
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun stop(context: Context) {
            activeInstance?.handleStop()
        }

        fun setSpeed(speed: Float) {
            activeInstance?.handleSetSpeed(speed)
        }

        fun reloadEngine() {
            activeInstance?.handleReloadEngine()
        }

        fun setSleepTimer(preset: SleepTimerPreset) {
            val instance = activeInstance
            if (instance != null) {
                pendingSleepTimer = SleepTimerPreset.OFF
                instance.handleSetSleepTimer(preset)
            } else {
                pendingSleepTimer = preset
                _session.update {
                    it.copy(
                        sleepTimer = SleepTimerState(
                            preset = preset,
                            remainingMs = preset.durationMs ?: 0L,
                        ),
                    )
                }
            }
        }
    }
}
