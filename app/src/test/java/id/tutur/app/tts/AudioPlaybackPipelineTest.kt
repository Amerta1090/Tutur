package id.tutur.app.tts

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class AudioPlaybackPipelineTest {

    @Test
    fun playsAllSentencesAndInsertsNaturalPauses() = runBlocking {
        val engine = FakeTtsEngine(samplesPerChunk = 1102) // ~50ms at 22050 Hz
        val sink = FakeAudioSink(autoAdvanceHead = true)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        try {
            val chapter = "Kalimat pertama selesai. Kalimat kedua akhir paragraf.\n\nParagraf baru."
            pipeline.loadChapter(chapter)
            pipeline.playFrom(0)

            awaitCondition { pipeline.progress.value.status == PlaybackStatus.COMPLETED }

            assertEquals(3, engine.synthesizedTexts.size)
            assertEquals(2, pipeline.progress.value.sentenceIndex)
            // Expected frames: 3 speech chunks (3 * 1102) + 320ms + 650ms + 650ms silence at 22050 Hz
            val expectedSilence = (22050L * 320 / 1000) + (22050L * 650 / 1000) * 2
            val expectedTotal = 3L * 1102L + expectedSilence
            assertEquals(expectedTotal, sink.totalWrittenFrames.get())
        } finally {
            pipeline.release()
        }
    }

    @Test
    fun pauseAndResumeKeepPipelineAliveAndFinishCleanly() = runBlocking {
        val engine = FakeTtsEngine(samplesPerChunk = 2205, synthDelayMs = 25L)
        val sink = FakeAudioSink(autoAdvanceHead = false)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        try {
            pipeline.loadChapter("Satu kalimat. Dua kalimat. Tiga kalimat.")
            pipeline.playFrom(0)

            awaitCondition { pipeline.progress.value.status == PlaybackStatus.PLAYING }
            pipeline.pause()
            assertEquals(PlaybackStatus.PAUSED, pipeline.progress.value.status)
            assertTrue(sink.pausedCount.get() >= 1)

            pipeline.resume()
            assertEquals(PlaybackStatus.PLAYING, pipeline.progress.value.status)

            // Simulate hardware DAC playing through all written frames
            sink.autoAdvanceHead = true
            sink.advanceHeadToWritten()

            awaitCondition { pipeline.progress.value.status == PlaybackStatus.COMPLETED }
            assertEquals(3, engine.synthesizedTexts.size)
        } finally {
            pipeline.release()
        }
    }

    @Test
    fun rapidSeekCancelsPreviousGenerationAndStartsTargetSentence() = runBlocking {
        val engine = FakeTtsEngine(samplesPerChunk = 1102, synthDelayMs = 40L)
        val sink = FakeAudioSink(autoAdvanceHead = true)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        try {
            pipeline.loadChapter("Kalimat nol. Kalimat satu. Kalimat dua. Kalimat tiga.")
            pipeline.playFrom(0)
            delay(15L)
            pipeline.playFrom(2)

            awaitCondition { pipeline.progress.value.status == PlaybackStatus.COMPLETED }

            assertTrue("Expected flush on seek", sink.flushCount.get() >= 2)
            assertTrue("Expected target sentence 2 to be synthesized", engine.synthesizedTexts.any { it.contains("Kalimat dua") })
            assertEquals(3, pipeline.progress.value.sentenceIndex)
        } finally {
            pipeline.release()
        }
    }

    @Test
    fun setSpeedClampsRangeAndAppliesOnActivePlayback() = runBlocking {
        val engine = FakeTtsEngine(samplesPerChunk = 1102, synthDelayMs = 30L)
        val sink = FakeAudioSink(autoAdvanceHead = true)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        try {
            pipeline.loadChapter("Kalimat pertama. Kalimat kedua.")
            pipeline.setSpeed(5.0f)
            assertEquals(AudioPlaybackPipeline.MAX_SPEED, pipeline.progress.value.speed, 0.001f)

            pipeline.setSpeed(0.2f)
            assertEquals(AudioPlaybackPipeline.MIN_SPEED, pipeline.progress.value.speed, 0.001f)

            pipeline.playFrom(0)
            awaitCondition { pipeline.progress.value.status == PlaybackStatus.PLAYING }
            pipeline.setSpeed(1.5f)

            awaitCondition { pipeline.progress.value.status == PlaybackStatus.COMPLETED }
            assertEquals(1.5f, pipeline.progress.value.speed, 0.001f)
            assertTrue("Engine should have synthesized at 1.5x", engine.speedsUsed.contains(1.5f))
        } finally {
            pipeline.release()
        }
    }

    @Test
    fun syncClockUpdatesSentenceAndWordIndexFromPlaybackHead() = runBlocking {
        // 1 second of audio per sentence (22050 frames)
        val engine = FakeTtsEngine(samplesPerChunk = 22050)
        val sink = FakeAudioSink(autoAdvanceHead = false)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        try {
            pipeline.loadChapter("Satu dua tiga empat.")
            pipeline.playFrom(0)

            awaitCondition { sink.totalWrittenFrames.get() >= 22050L }

            // Advance head past 50ms DAC latency + ~80% of 1s speech
            val targetHead = (22050L * 50 / 1000) + (22050L * 85 / 100)
            sink.headPosition.set(targetHead)

            awaitCondition { pipeline.progress.value.wordIndex >= 2 }
            assertEquals(0, pipeline.progress.value.sentenceIndex)
            assertTrue("Expected wordIndex >= 2, got ${pipeline.progress.value.wordIndex}", pipeline.progress.value.wordIndex >= 2)
        } finally {
            pipeline.release()
        }
    }

    @Test
    fun drainLoopExitsGracefullyWhenPlaybackHeadStalls() = runBlocking {
        val engine = FakeTtsEngine(samplesPerChunk = 1102)
        // Simulates an OEM AudioTrack whose playbackHeadPosition never reaches writtenFrames
        val sink = FakeAudioSink(autoAdvanceHead = false)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        try {
            pipeline.loadChapter("Kalimat uji stall guard.")
            pipeline.playFrom(0)

            awaitCondition(timeoutMs = 2_000L) {
                pipeline.progress.value.status == PlaybackStatus.COMPLETED
            }
            assertEquals(PlaybackStatus.COMPLETED, pipeline.progress.value.status)
        } finally {
            pipeline.release()
        }
    }

    @Test
    fun releaseIsIdempotentAndFreesSinkAndEngine() = runBlocking {
        val engine = FakeTtsEngine(samplesPerChunk = 1102)
        val sink = FakeAudioSink(autoAdvanceHead = true)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        pipeline.loadChapter("Tes rilis.")
        pipeline.release()
        pipeline.release()

        assertTrue(engine.released.get())
        assertEquals(1, sink.releaseCount.get())
    }

    @Test
    fun setVolumeClampsGainAndDelegatesToSink() {
        val engine = FakeTtsEngine(samplesPerChunk = 1102)
        val sink = FakeAudioSink(autoAdvanceHead = true)
        val pipeline = AudioPlaybackPipeline(engine = engine, audioSink = sink)

        try {
            pipeline.setVolume(0.4f)
            assertEquals(0.4f, sink.lastVolume, 0.001f)
            pipeline.setVolume(-0.5f)
            assertEquals(0.0f, sink.lastVolume, 0.001f)
            pipeline.setVolume(2.0f)
            assertEquals(1.0f, sink.lastVolume, 0.001f)
        } finally {
            pipeline.release()
        }
    }

    private suspend fun awaitCondition(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("Timed out waiting for condition after ${timeoutMs}ms")
            }
            delay(10L)
        }
    }

    private class FakeTtsEngine(
        private val samplesPerChunk: Int,
        private val synthDelayMs: Long = 0L,
        override val sampleRate: Int = 22050,
    ) : TtsEngine {
        override val name: String = "FakeTTS"
        val synthesizedTexts: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val speedsUsed: MutableList<Float> = Collections.synchronizedList(mutableListOf())
        val released = AtomicBoolean(false)

        override suspend fun synthesize(
            text: String,
            speed: Float,
            shouldContinue: () -> Boolean,
        ): SynthesizedAudio? {
            if (!shouldContinue() || released.get()) return null
            if (synthDelayMs > 0L) {
                var elapsed = 0L
                while (elapsed < synthDelayMs) {
                    if (!shouldContinue() || released.get()) return null
                    delay(5L)
                    elapsed += 5L
                }
            }
            if (!shouldContinue() || released.get()) return null
            synthesizedTexts.add(text)
            speedsUsed.add(speed)
            return SynthesizedAudio(FloatArray(samplesPerChunk) { 0.1f }, sampleRate)
        }

        override fun release() {
            released.set(true)
        }
    }

    private class FakeAudioSink(
        @Volatile var autoAdvanceHead: Boolean,
    ) : AudioSink {
        val totalWrittenFrames = AtomicLong(0L)
        val headPosition = AtomicLong(0L)
        val pausedCount = AtomicInteger(0)
        val flushCount = AtomicInteger(0)
        val releaseCount = AtomicInteger(0)
        @Volatile var lastVolume: Float = 1.0f

        override fun configure(sampleRate: Int) = Unit

        override fun play() = Unit

        override fun pause() {
            pausedCount.incrementAndGet()
        }

        override fun flush() {
            flushCount.incrementAndGet()
            totalWrittenFrames.set(0L)
            headPosition.set(0L)
        }

        override fun write(pcm16: ShortArray, offset: Int, size: Int): Int {
            val updated = totalWrittenFrames.addAndGet(size.toLong())
            if (autoAdvanceHead) {
                headPosition.set(updated)
            }
            return size
        }

        override fun playbackHeadPosition(): Long = headPosition.get()

        override fun setVolume(gain: Float) {
            lastVolume = gain
        }

        override fun release() {
            releaseCount.incrementAndGet()
        }

        fun advanceHeadToWritten() {
            headPosition.set(totalWrittenFrames.get())
        }
    }
}
