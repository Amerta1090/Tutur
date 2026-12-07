package id.tutur.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerStateTest {

    @Test
    fun fadeGainStaysFullUntilLastFiveSecondsThenRampsToZero() {
        assertEquals(1.0f, SleepTimerState.computeFadeGain(60_000L), 0.001f)
        assertEquals(1.0f, SleepTimerState.computeFadeGain(5_000L), 0.001f)
        assertEquals(0.5f, SleepTimerState.computeFadeGain(2_500L), 0.001f)
        assertEquals(0.2f, SleepTimerState.computeFadeGain(1_000L), 0.001f)
        assertEquals(0.0f, SleepTimerState.computeFadeGain(0L), 0.001f)
        assertEquals(0.0f, SleepTimerState.computeFadeGain(-500L), 0.001f)
    }

    @Test
    fun formatBadgeAndPresetsMatchExpectedLabelsAndDurations() {
        assertEquals(10 * 60_000L, SleepTimerPreset.MIN_10.durationMs)
        assertEquals(15 * 60_000L, SleepTimerPreset.MIN_15.durationMs)
        assertEquals(30 * 60_000L, SleepTimerPreset.MIN_30.durationMs)
        assertEquals(60 * 60_000L, SleepTimerPreset.MIN_60.durationMs)
        assertNull(SleepTimerPreset.END_OF_CHAPTER.durationMs)
        assertNull(SleepTimerPreset.OFF.durationMs)

        val off = SleepTimerState()
        assertFalse(off.isActive)
        assertEquals("", off.formatBadge())

        val endOfChapter = SleepTimerState(preset = SleepTimerPreset.END_OF_CHAPTER)
        assertTrue(endOfChapter.isActive)
        assertEquals("Akhir bab", endOfChapter.formatBadge())

        val timed = SleepTimerState(preset = SleepTimerPreset.MIN_15, remainingMs = 892_100L)
        assertTrue(timed.isActive)
        assertEquals("14:53", timed.formatBadge())
        assertEquals("00:00", SleepTimerState.formatRemainingMs(0L))
    }
}
