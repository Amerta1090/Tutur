package id.tutur.app.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class PlaybackStatus {
    IDLE,
    BUFFERING,
    PLAYING,
    PAUSED,
    COMPLETED,
    ERROR,
}

data class PlaybackProgress(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val sentenceIndex: Int = 0,
    val wordIndex: Int = 0,
    val speed: Float = 1.0f,
    val engineName: String = "",
    val errorMessage: String? = null,
)

interface AudioSink {
    fun configure(sampleRate: Int)
    fun play()
    fun pause()
    fun flush()
    fun write(pcm16: ShortArray, offset: Int, size: Int): Int
    fun playbackHeadPosition(): Long
    fun setVolume(gain: Float) = Unit
    fun release()
}

class AndroidAudioTrackSink : AudioSink {
    private val lock = Any()

    @Volatile
    private var audioTrack: AudioTrack? = null
    private var configuredSampleRate: Int = 0
    private var currentVolume: Float = 1.0f
    private var released = false

    override fun configure(sampleRate: Int) {
        synchronized(lock) {
            if (released) return
            if (audioTrack != null && configuredSampleRate == sampleRate) return
            releaseTrackLocked()

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(sampleRate / 4)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf * 2)
                .build()

            track.setVolume(currentVolume)
            audioTrack = track
            configuredSampleRate = sampleRate
        }
    }

    override fun play() {
        synchronized(lock) {
            val track = audioTrack ?: return
            if (released) return
            runCatching {
                if (track.state == AudioTrack.STATE_INITIALIZED &&
                    track.playState != AudioTrack.PLAYSTATE_PLAYING
                ) {
                    track.play()
                }
            }
        }
    }

    override fun pause() {
        synchronized(lock) {
            val track = audioTrack ?: return
            if (released) return
            runCatching {
                if (track.state == AudioTrack.STATE_INITIALIZED &&
                    track.playState == AudioTrack.PLAYSTATE_PLAYING
                ) {
                    track.pause()
                }
            }
        }
    }

    override fun flush() {
        synchronized(lock) {
            val track = audioTrack ?: return
            if (released) return
            runCatching {
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause()
                    }
                    track.flush()
                }
            }
        }
    }

    override fun write(pcm16: ShortArray, offset: Int, size: Int): Int {
        synchronized(lock) {
            val track = audioTrack ?: return 0
            if (released || track.state != AudioTrack.STATE_INITIALIZED) return 0
            return runCatching {
                track.write(pcm16, offset, size, AudioTrack.WRITE_NON_BLOCKING)
            }.getOrDefault(0)
        }
    }

    override fun playbackHeadPosition(): Long {
        synchronized(lock) {
            val track = audioTrack ?: return 0L
            if (released || track.state != AudioTrack.STATE_INITIALIZED) return 0L
            return runCatching {
                track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            }.getOrDefault(0L)
        }
    }

    override fun setVolume(gain: Float) {
        synchronized(lock) {
            currentVolume = gain.coerceIn(0f, 1f)
            val track = audioTrack ?: return
            if (!released && track.state == AudioTrack.STATE_INITIALIZED) {
                runCatching { track.setVolume(currentVolume) }
            }
        }
    }

    override fun release() {
        synchronized(lock) {
            released = true
            releaseTrackLocked()
        }
    }

    private fun releaseTrackLocked() {
        val track = audioTrack ?: return
        audioTrack = null
        configuredSampleRate = 0
        runCatching {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                }
                track.flush()
            }
            track.release()
        }
    }
}

private data class SynthesizedChunk(
    val sentenceIndex: Int,
    val pcm16: ShortArray,
    val sampleRate: Int,
    val trailingSilenceMs: Int,
    val wordTimings: List<WordTiming>,
)

private data class PlayedSpan(
    val sentenceIndex: Int,
    val wordTimings: List<WordTiming>,
    val startFrame: Long,
    val speechEndFrame: Long,
    val totalEndFrame: Long,
)

class AudioPlaybackPipeline(
    private val engine: TtsEngine,
    private val audioSink: AudioSink = AndroidAudioTrackSink(),
    private val ownsEngine: Boolean = true,
    private val producerDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val consumerDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val tickerDispatcher: CoroutineDispatcher = Dispatchers.Default,
    externalScope: CoroutineScope? = null,
) {
    private val ownsScope = externalScope == null
    private val scope = externalScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _progress = MutableStateFlow(PlaybackProgress(engineName = engine.name))
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    @Volatile
    private var segments: List<SentenceSegment> = emptyList()

    @Volatile
    private var currentSpeed: Float = 1.0f

    @Volatile
    private var speedChangedWhilePaused: Boolean = false

    private val isPaused = MutableStateFlow(false)
    private val playbackStateLock = Any()
    private val generation = AtomicLong(0L)
    private val released = AtomicBoolean(false)

    @Volatile
    private var playbackJob: Job? = null

    fun loadChapter(chapterText: String): List<SentenceSegment> {
        val chunked = TextProcessor.chunkChapter(chapterText)
        loadSegments(chunked)
        return chunked
    }

    fun loadSegments(newSegments: List<SentenceSegment>) {
        stop()
        segments = newSegments
        _progress.update {
            it.copy(
                status = PlaybackStatus.IDLE,
                sentenceIndex = 0,
                wordIndex = 0,
                errorMessage = null,
            )
        }
    }

    fun playFrom(sentenceIndex: Int) {
        if (released.get()) return
        val currentSegments = segments
        if (currentSegments.isEmpty()) {
            _progress.update { it.copy(status = PlaybackStatus.IDLE, sentenceIndex = 0, wordIndex = 0) }
            return
        }

        val targetIndex = sentenceIndex.coerceIn(0, currentSegments.lastIndex)
        val myGen = generation.incrementAndGet()
        val previousJob = playbackJob
        isPaused.value = false
        speedChangedWhilePaused = false

        _progress.update {
            it.copy(
                status = PlaybackStatus.BUFFERING,
                sentenceIndex = targetIndex,
                wordIndex = 0,
                speed = currentSpeed,
                engineName = engine.name,
                errorMessage = null,
            )
        }

        playbackJob = scope.launch(producerDispatcher) {
            previousJob?.cancelAndJoin()
            if (generation.get() != myGen || released.get()) return@launch

            audioSink.pause()
            audioSink.flush()

            try {
                runPipeline(
                    segments = currentSegments,
                    startIndex = targetIndex,
                    speed = currentSpeed,
                    myGen = myGen,
                )
            } catch (_: CancellationException) {
                // Expected on seek/stop/release
            } catch (e: Exception) {
                if (generation.get() == myGen && !released.get()) {
                    audioSink.pause()
                    audioSink.flush()
                    _progress.update {
                        it.copy(
                            status = PlaybackStatus.ERROR,
                            errorMessage = e.message ?: "Gagal memutar audio TTS",
                        )
                    }
                }
            }
        }
    }

    fun pause() {
        if (released.get()) return
        synchronized(playbackStateLock) {
            val status = _progress.value.status
            if (status != PlaybackStatus.PLAYING && status != PlaybackStatus.BUFFERING) return
            isPaused.value = true
            audioSink.pause()
            _progress.update { it.copy(status = PlaybackStatus.PAUSED) }
        }
    }

    fun resume() {
        if (released.get()) return
        if (_progress.value.status != PlaybackStatus.PAUSED) return
        if (speedChangedWhilePaused) {
            playFrom(_progress.value.sentenceIndex)
            return
        }
        synchronized(playbackStateLock) {
            if (_progress.value.status != PlaybackStatus.PAUSED) return
            isPaused.value = false
            audioSink.play()
            _progress.update { it.copy(status = PlaybackStatus.PLAYING) }
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        if (clamped == currentSpeed) return
        currentSpeed = clamped
        _progress.update { it.copy(speed = clamped) }

        when (_progress.value.status) {
            PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING -> playFrom(_progress.value.sentenceIndex)
            PlaybackStatus.PAUSED -> speedChangedWhilePaused = true
            else -> Unit
        }
    }

    fun setVolume(gain: Float) {
        if (!released.get()) {
            audioSink.setVolume(gain.coerceIn(0f, 1f))
        }
    }

    fun stop() {
        generation.incrementAndGet()
        isPaused.value = false
        speedChangedWhilePaused = false
        playbackJob?.cancel()
        playbackJob = null
        audioSink.pause()
        audioSink.flush()
        _progress.update {
            it.copy(status = PlaybackStatus.IDLE, errorMessage = null)
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        generation.incrementAndGet()
        isPaused.value = false
        playbackJob?.cancel()
        playbackJob = null
        audioSink.release()
        if (ownsEngine) {
            engine.release()
        }
        if (ownsScope) {
            scope.cancel()
        }
    }

    private suspend fun runPipeline(
        segments: List<SentenceSegment>,
        startIndex: Int,
        speed: Float,
        myGen: Long,
    ) = coroutineScope {
        val channel = Channel<SynthesizedChunk>(capacity = LOOKAHEAD_CAPACITY)
        val spans = CopyOnWriteArrayList<PlayedSpan>()
        val activeSampleRate = AtomicInteger(engine.sampleRate.coerceAtLeast(8000))
        val writtenFrames = AtomicLong(0L)
        val headOffset = AtomicLong(0L)

        // Stage 2: Lookahead Producer (always pre-generates up to 3 chunks ahead)
        val producer = launch(producerDispatcher) {
            try {
                for (i in startIndex..segments.lastIndex) {
                    if (!isActive || generation.get() != myGen) break
                    val segment = segments[i]
                    val pieces = if (i == startIndex) {
                        TextProcessor.splitForFastStart(segment)
                    } else {
                        val wordCount = TextProcessor.estimateWordTimings(segment.text).size
                        listOf(
                            FastStartPiece(
                                text = segment.text,
                                normalizedText = segment.normalizedText,
                                wordStartIndex = 0,
                                wordEndIndex = wordCount,
                                isSentenceEnd = true,
                            ),
                        )
                    }

                    for (piece in pieces) {
                        if (!isActive || generation.get() != myGen) break
                        val synthesized = engine.synthesize(
                            text = piece.normalizedText,
                            speed = speed,
                            shouldContinue = { isActive && generation.get() == myGen && !released.get() },
                        ) ?: continue

                        if (!isActive || generation.get() != myGen) break

                        val pieceTimings = TextProcessor.estimateWordTimings(piece.text).map { wt ->
                            wt.copy(wordIndex = piece.wordStartIndex + wt.wordIndex)
                        }
                        val silenceMs = when {
                            !piece.isSentenceEnd -> 0
                            segment.isParagraphEnd -> PARAGRAPH_PAUSE_MS
                            else -> SENTENCE_PAUSE_MS
                        }
                        channel.send(
                            SynthesizedChunk(
                                sentenceIndex = segment.index,
                                pcm16 = floatToPcm16(synthesized.samples),
                                sampleRate = synthesized.sampleRate,
                                trailingSilenceMs = silenceMs,
                                wordTimings = pieceTimings,
                            ),
                        )
                    }
                }
            } finally {
                channel.close()
            }
        }

        // Stage 4: Sync Clock (16ms ticker with -50ms DAC latency compensation)
        val ticker = launch(tickerDispatcher) {
            while (isActive && generation.get() == myGen) {
                if (!isPaused.value && spans.isNotEmpty()) {
                    val rawHead = (audioSink.playbackHeadPosition() - headOffset.get()).coerceAtLeast(0L)
                    val latencyFrames = activeSampleRate.get().toLong() * DAC_LATENCY_MS / 1000L
                    val effectiveFrame = (rawHead - latencyFrames).coerceAtLeast(0L)

                    val span = findSpanAt(spans, effectiveFrame)
                    if (span != null) {
                        val speechDur = (span.speechEndFrame - span.startFrame).coerceAtLeast(1L)
                        val frac = ((effectiveFrame - span.startFrame).toFloat() / speechDur).coerceIn(0f, 1f)
                        val wordIdx = TextProcessor.findWordIndexAt(span.wordTimings, frac)

                        _progress.update { current ->
                            if (current.status == PlaybackStatus.PLAYING &&
                                (current.sentenceIndex != span.sentenceIndex || current.wordIndex != wordIdx)
                            ) {
                                current.copy(sentenceIndex = span.sentenceIndex, wordIndex = wordIdx)
                            } else {
                                current
                            }
                        }
                    }
                }
                delay(SYNC_TICK_MS)
            }
        }

        // Stage 3: AudioTrack Consumer (MODE_STREAM PCM 16-bit + natural silence pauses)
        val consumer = launch(consumerDispatcher) {
            var configured = false
            for (chunk in channel) {
                if (!isActive || generation.get() != myGen) break

                if (!configured || activeSampleRate.get() != chunk.sampleRate) {
                    activeSampleRate.set(chunk.sampleRate)
                    audioSink.configure(chunk.sampleRate)
                    headOffset.set(audioSink.playbackHeadPosition())
                    writtenFrames.set(0L)
                    spans.clear()
                    configured = true
                }

                val startFrame = writtenFrames.get()
                val speechEndFrame = startFrame + chunk.pcm16.size
                val silenceFrames = (chunk.sampleRate.toLong() * chunk.trailingSilenceMs / 1000L).toInt()
                val totalEndFrame = speechEndFrame + silenceFrames

                spans.add(
                    PlayedSpan(
                        sentenceIndex = chunk.sentenceIndex,
                        wordTimings = chunk.wordTimings,
                        startFrame = startFrame,
                        speechEndFrame = speechEndFrame,
                        totalEndFrame = totalEndFrame,
                    ),
                )

                synchronized(playbackStateLock) {
                    if (!isPaused.value && generation.get() == myGen && !released.get()) {
                        audioSink.play()
                        _progress.update {
                            if (it.status == PlaybackStatus.BUFFERING) {
                                it.copy(
                                    status = PlaybackStatus.PLAYING,
                                    sentenceIndex = chunk.sentenceIndex,
                                    wordIndex = chunk.wordTimings.firstOrNull()?.wordIndex ?: 0,
                                )
                            } else {
                                it
                            }
                        }
                    }
                }

                writtenFrames.addAndGet(writeChunked(chunk.pcm16, myGen))
                if (silenceFrames > 0 && isActive && generation.get() == myGen) {
                    writtenFrames.addAndGet(writeChunked(ShortArray(silenceFrames), myGen))
                }
            }

            // Wait for hardware DAC to drain remaining buffered frames (with stall-guard for OEM AudioTracks)
            var lastPlayed = -1L
            var stalledMs = 0L
            while (isActive && generation.get() == myGen && writtenFrames.get() > 0L) {
                if (isPaused.value) {
                    isPaused.first { !it }
                    stalledMs = 0L
                    continue
                }
                val played = (audioSink.playbackHeadPosition() - headOffset.get()).coerceAtLeast(0L)
                if (played >= writtenFrames.get()) break
                if (played == lastPlayed) {
                    stalledMs += SYNC_TICK_MS
                    if (stalledMs >= DRAIN_STALL_TIMEOUT_MS) break
                } else {
                    lastPlayed = played
                    stalledMs = 0L
                }
                delay(SYNC_TICK_MS)
            }
        }

        producer.join()
        consumer.join()
        ticker.cancel()

        if (generation.get() == myGen && !released.get()) {
            val lastSentence = segments.last().index
            _progress.update {
                it.copy(
                    status = PlaybackStatus.COMPLETED,
                    sentenceIndex = lastSentence,
                )
            }
        }
    }

    private suspend fun writeChunked(pcm16: ShortArray, myGen: Long): Long {
        var offset = 0
        var totalWritten = 0L
        while (offset < pcm16.size && generation.get() == myGen && !released.get()) {
            if (isPaused.value) {
                isPaused.first { !it }
                if (generation.get() != myGen || released.get()) break
            }
            val count = minOf(WRITE_BLOCK_FRAMES, pcm16.size - offset)
            val written = audioSink.write(pcm16, offset, count)
            if (written <= 0) {
                delay(SYNC_TICK_MS)
                continue
            }
            offset += written
            totalWritten += written
        }
        return totalWritten
    }

    private fun findSpanAt(spans: List<PlayedSpan>, frame: Long): PlayedSpan? {
        for (i in spans.indices) {
            val span = spans[i]
            if (frame < span.totalEndFrame) return span
        }
        return spans.lastOrNull()
    }

    companion object {
        const val LOOKAHEAD_CAPACITY = 3
        const val SENTENCE_PAUSE_MS = 320
        const val PARAGRAPH_PAUSE_MS = 650
        const val DAC_LATENCY_MS = 50L
        const val SYNC_TICK_MS = 16L
        const val DRAIN_STALL_TIMEOUT_MS = 500L
        const val MIN_SPEED = 0.75f
        const val MAX_SPEED = 2.0f
        private const val WRITE_BLOCK_FRAMES = 2048

        internal fun floatToPcm16(samples: FloatArray): ShortArray {
            val out = ShortArray(samples.size)
            for (i in samples.indices) {
                out[i] = (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
            return out
        }
    }
}
