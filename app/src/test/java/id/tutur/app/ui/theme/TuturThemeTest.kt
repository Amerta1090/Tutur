package id.tutur.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TuturThemeTest {

    @Test
    fun sepiaPaletteMatchesDesignSpec() {
        val sepia = paletteFor(TuturThemeMode.SEPIA)
        assertEquals(Color(0xFFF6EFE2), sepia.canvas)
        assertEquals(Color(0xFFEDE3D2), sepia.surface)
        assertEquals(Color(0xFF2E251C), sepia.textPrimary)
        assertEquals(Color(0xFFB85D3B), sepia.accent)
        assertFalse(TuturThemeMode.SEPIA.isDark)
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
        assertTrue(TuturThemeMode.MALAM.isDark)
    }
}
