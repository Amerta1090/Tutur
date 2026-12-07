package id.tutur.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class TuturThemeMode(val label: String, val isDark: Boolean) {
    SEPIA("Sepia", false),
    SIANG("Siang", false),
    MALAM("Malam", true),
}

@Immutable
data class TuturPalette(
    val canvas: Color,
    val surface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val highlightSentence: Color,
    val highlightWord: Color,
)

private val SepiaPalette = TuturPalette(
    canvas = SepiaCanvas,
    surface = SepiaSurface,
    textPrimary = SepiaTextPrimary,
    textSecondary = SepiaTextSecondary,
    accent = SepiaAccent,
    highlightSentence = SepiaHighlightSentence,
    highlightWord = SepiaHighlightWord,
)

private val SiangPalette = TuturPalette(
    canvas = SiangCanvas,
    surface = SiangSurface,
    textPrimary = SiangTextPrimary,
    textSecondary = SiangTextSecondary,
    accent = SiangAccent,
    highlightSentence = SiangHighlightSentence,
    highlightWord = SiangHighlightWord,
)

private val MalamPalette = TuturPalette(
    canvas = MalamCanvas,
    surface = MalamSurface,
    textPrimary = MalamTextPrimary,
    textSecondary = MalamTextSecondary,
    accent = MalamAccent,
    highlightSentence = MalamHighlightSentence,
    highlightWord = MalamHighlightWord,
)

fun paletteFor(mode: TuturThemeMode): TuturPalette = when (mode) {
    TuturThemeMode.SEPIA -> SepiaPalette
    TuturThemeMode.SIANG -> SiangPalette
    TuturThemeMode.MALAM -> MalamPalette
}

private fun colorSchemeFor(mode: TuturThemeMode, p: TuturPalette): ColorScheme =
    if (mode.isDark) {
        darkColorScheme(
            primary = p.accent,
            onPrimary = OnAccentDark,
            background = p.canvas,
            onBackground = p.textPrimary,
            surface = p.surface,
            onSurface = p.textPrimary,
            onSurfaceVariant = p.textSecondary,
        )
    } else {
        lightColorScheme(
            primary = p.accent,
            onPrimary = OnAccentLight,
            background = p.canvas,
            onBackground = p.textPrimary,
            surface = p.surface,
            onSurface = p.textPrimary,
            onSurfaceVariant = p.textSecondary,
        )
    }

val LocalTuturPalette = staticCompositionLocalOf { paletteFor(TuturThemeMode.SEPIA) }

@Composable
fun TuturTheme(
    mode: TuturThemeMode = TuturThemeMode.SEPIA,
    content: @Composable () -> Unit,
) {
    val palette = paletteFor(mode)
    CompositionLocalProvider(LocalTuturPalette provides palette) {
        MaterialTheme(
            colorScheme = colorSchemeFor(mode, palette),
            typography = TuturTypography,
            content = content,
        )
    }
}
