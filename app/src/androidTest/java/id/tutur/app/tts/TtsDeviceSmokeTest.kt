package id.tutur.app.tts

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TtsDeviceSmokeTest {

    @Test
    fun indonesianPlaybackStreamsAcrossSentencesWithSyncedProgress() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = createTtsEngine(context)
        val pipeline = AudioPlaybackPipeline(engine = engine)

        try {
            val chapter = "Selamat pagi dari Tutur. Audio buku luring ini mengalir lancar tanpa jeda."
            pipeline.loadChapter(chapter)
            pipeline.playFrom(0)

            var sawPlaying = false
            var sawSentenceOne = false
            val deadline = System.currentTimeMillis() + 20_000L

            while (System.currentTimeMillis() < deadline) {
                val p = pipeline.progress.value
                if (p.status == PlaybackStatus.PLAYING) sawPlaying = true
                if (p.sentenceIndex >= 1) sawSentenceOne = true
                if (p.status == PlaybackStatus.COMPLETED || p.status == PlaybackStatus.ERROR) break
                delay(50L)
            }

            val finalProgress = pipeline.progress.value
            assertTrue("Expected PLAYING state, got $finalProgress", sawPlaying)
            assertTrue("Expected progress to advance to sentence 1, got $finalProgress", sawSentenceOne)
            assertEquals("Expected COMPLETED, got $finalProgress", PlaybackStatus.COMPLETED, finalProgress.status)
        } finally {
            pipeline.release()
        }
    }
}
