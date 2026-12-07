package id.tutur.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TuturThemeTest {

    @Test
    fun allThreePalettesMatchDesignSpecAndReuseConstantInstances() {
        val sepia = paletteFor(TuturThemeMode.SEPIA)
        assertEquals(Color(0xFFF6EFE2), sepia.canvas)
        assertEquals(Color(0xFFEDE3D2), sepia.surface)
        assertEquals(Color(0xFF2E251C), sepia.textPrimary)
        assertEquals(Color(0xFF6E5D4B), sepia.textSecondary)
        assertEquals(Color(0xFFB85D3B), sepia.accent)
        assertEquals(Color(0xFFE8D7BC), sepia.highlightSentence)
        assertEquals(Color(0xFFD9B68C), sepia.highlightWord)
        assertFalse(TuturThemeMode.SEPIA.isDark)

        val siang = paletteFor(TuturThemeMode.SIANG)
        assertEquals(Color(0xFFFAF9F6), siang.canvas)
        assertEquals(Color(0xFFF0EEE9), siang.surface)
        assertEquals(Color(0xFF1C1E21), siang.textPrimary)
        assertEquals(Color(0xFF5F6368), siang.textSecondary)
        assertEquals(Color(0xFF2B6CB0), siang.accent)
        assertEquals(Color(0xFFE6F0FA), siang.highlightSentence)
        assertEquals(Color(0xFFBDD8F2), siang.highlightWord)
        assertFalse(TuturThemeMode.SIANG.isDark)

        val malam = paletteFor(TuturThemeMode.MALAM)
        assertEquals(Color(0xFF16181D), malam.canvas)
        assertEquals(Color(0xFF20232B), malam.surface)
        assertEquals(Color(0xFFD8DCE3), malam.textPrimary)
        assertEquals(Color(0xFF8A92A0), malam.textSecondary)
        assertEquals(Color(0xFFE09165), malam.accent)
        assertEquals(Color(0xFF262C38), malam.highlightSentence)
        assertEquals(Color(0xFF3B4659), malam.highlightWord)
        assertTrue(TuturThemeMode.MALAM.isDark)

        // Ensure paletteFor returns constant instances without reallocating
        TuturThemeMode.entries.forEach { mode ->
            assertSame(paletteFor(mode), paletteFor(mode))
        }
    }

    @Test
    fun siangAndMalamAvoidPureBlackAndPureWhite() {
        val pureWhite = Color(0xFFFFFFFF)
        val pureBlack = Color(0xFF000000)

        TuturThemeMode.entries.forEach { mode ->
            val p = paletteFor(mode)
            assertNotEquals("Canvas must not be pure white", pureWhite, p.canvas)
            assertNotEquals("Canvas must not be pure black", pureBlack, p.canvas)
            assertNotEquals("Text must not be pure white", pureWhite, p.textPrimary)
            assertNotEquals("Text must not be pure black", pureBlack, p.textPrimary)
        }
    }
}
