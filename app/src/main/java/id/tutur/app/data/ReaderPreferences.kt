package id.tutur.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import id.tutur.app.tts.AudioPlaybackPipeline
import id.tutur.app.ui.theme.TuturThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ReaderFont(val label: String) {
    LITERATA("Literata"),
    JAKARTA_SANS("Jakarta Sans"),
}

enum class HighlightMode(val label: String) {
    WORD_AND_SENTENCE("Kata + Kalimat"),
    SENTENCE_ONLY("Kalimat saja"),
    OFF("Mati"),
}

data class ReaderPrefs(
    val themeMode: TuturThemeMode = TuturThemeMode.SEPIA,
    val fontSizeSp: Int = DEFAULT_FONT_SIZE_SP,
    val font: ReaderFont = ReaderFont.LITERATA,
    val highlightMode: HighlightMode = HighlightMode.WORD_AND_SENTENCE,
    val speechSpeed: Float = 1.0f,
    val preferSystemTts: Boolean = false,
    val voiceOnboardingDismissed: Boolean = false,
) {
    companion object {
        const val MIN_FONT_SIZE_SP = 14
        const val MAX_FONT_SIZE_SP = 28
        const val DEFAULT_FONT_SIZE_SP = 18

        fun clampFontSize(sp: Int): Int = sp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
        fun clampSpeed(speed: Float): Float = speed.coerceIn(AudioPlaybackPipeline.MIN_SPEED, AudioPlaybackPipeline.MAX_SPEED)
    }
}

private val Context.readerPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tutur_reader_prefs",
)

class ReaderPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.readerPrefsDataStore

    val prefs: Flow<ReaderPrefs> = dataStore.data.map { p ->
        ReaderPrefs(
            themeMode = parseEnum(p[KEY_THEME], TuturThemeMode.SEPIA),
            fontSizeSp = ReaderPrefs.clampFontSize(p[KEY_FONT_SIZE] ?: ReaderPrefs.DEFAULT_FONT_SIZE_SP),
            font = parseEnum(p[KEY_FONT], ReaderFont.LITERATA),
            highlightMode = parseEnum(p[KEY_HIGHLIGHT_MODE], HighlightMode.WORD_AND_SENTENCE),
            speechSpeed = ReaderPrefs.clampSpeed(p[KEY_SPEED] ?: 1.0f),
            preferSystemTts = p[KEY_PREFER_SYSTEM_TTS] ?: false,
            voiceOnboardingDismissed = p[KEY_VOICE_ONBOARDING_DISMISSED] ?: false,
        )
    }

    suspend fun setThemeMode(mode: TuturThemeMode) {
        dataStore.edit { it[KEY_THEME] = mode.name }
    }

    suspend fun setFontSizeSp(sizeSp: Int) {
        dataStore.edit { it[KEY_FONT_SIZE] = ReaderPrefs.clampFontSize(sizeSp) }
    }

    suspend fun setFont(font: ReaderFont) {
        dataStore.edit { it[KEY_FONT] = font.name }
    }

    suspend fun setHighlightMode(mode: HighlightMode) {
        dataStore.edit { it[KEY_HIGHLIGHT_MODE] = mode.name }
    }

    suspend fun setSpeechSpeed(speed: Float) {
        dataStore.edit { it[KEY_SPEED] = ReaderPrefs.clampSpeed(speed) }
    }

    suspend fun setPreferSystemTts(preferSystem: Boolean) {
        dataStore.edit { it[KEY_PREFER_SYSTEM_TTS] = preferSystem }
    }

    suspend fun dismissVoiceOnboarding() {
        dataStore.edit { it[KEY_VOICE_ONBOARDING_DISMISSED] = true }
    }

    companion object {
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_FONT_SIZE = intPreferencesKey("font_size_sp")
        private val KEY_FONT = stringPreferencesKey("reader_font")
        private val KEY_HIGHLIGHT_MODE = stringPreferencesKey("highlight_mode")
        private val KEY_SPEED = floatPreferencesKey("speech_speed")
        private val KEY_PREFER_SYSTEM_TTS = booleanPreferencesKey("prefer_system_tts")
        private val KEY_VOICE_ONBOARDING_DISMISSED = booleanPreferencesKey("voice_onboarding_dismissed")

        internal inline fun <reified T : Enum<T>> parseEnum(raw: String?, default: T): T =
            if (raw == null) default else runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
