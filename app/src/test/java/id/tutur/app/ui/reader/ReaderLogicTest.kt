package id.tutur.app.ui.reader

import androidx.compose.ui.graphics.Color
import id.tutur.app.data.HighlightMode
import id.tutur.app.data.ReaderFont
import id.tutur.app.data.ReaderPreferencesRepository
import id.tutur.app.data.ReaderPrefs
import id.tutur.app.tts.TextProcessor
import id.tutur.app.ui.theme.TuturThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderLogicTest {

    @Test
    fun groupSegmentsIntoParagraphsPreservesExactTextAndBoundaries() {
        val chapter = "Kalimat satu. Kalimat dua.\n\nParagraf kedua di sini!"
        val segments = TextProcessor.chunkChapter(chapter)
        val paragraphs = groupSegmentsIntoParagraphs(chapter, segments)

        assertEquals(2, paragraphs.size)
        assertEquals("Kalimat satu. Kalimat dua.", paragraphs[0].text)
        assertEquals(2, paragraphs[0].segments.size)
        assertEquals("Paragraf kedua di sini!", paragraphs[1].text)
        assertEquals(1, paragraphs[1].segments.size)
    }

    @Test
    fun dualAnchorHighlightingRespectsAllThreeModes() {
        val chapter = "Pagi ini tenang. Kopi terasa hangat."
        val segments = TextProcessor.chunkChapter(chapter)
        val paragraph = groupSegmentsIntoParagraphs(chapter, segments).first()
        val sentColor = Color(0xFFE8D7BC)
        val wordColor = Color(0xFFD9B68C)

        val both = buildParagraphAnnotatedString(
            paragraph = paragraph,
            activeSentenceIndex = 1,
            activeWordIndex = 1,
            highlightMode = HighlightMode.WORD_AND_SENTENCE,
            sentenceHighlightColor = sentColor,
            wordHighlightColor = wordColor,
        )
        assertEquals(2, both.spanStyles.size)
        assertEquals(sentColor, both.spanStyles[0].item.background)
        assertEquals(wordColor, both.spanStyles[1].item.background)
        val highlightedWord = both.text.substring(both.spanStyles[1].start, both.spanStyles[1].end)
        assertEquals("terasa", highlightedWord)

        val sentenceOnly = buildParagraphAnnotatedString(
            paragraph = paragraph,
            activeSentenceIndex = 1,
            activeWordIndex = 1,
            highlightMode = HighlightMode.SENTENCE_ONLY,
            sentenceHighlightColor = sentColor,
            wordHighlightColor = wordColor,
        )
        assertEquals(1, sentenceOnly.spanStyles.size)
        assertEquals(sentColor, sentenceOnly.spanStyles[0].item.background)

        val off = buildParagraphAnnotatedString(
            paragraph = paragraph,
            activeSentenceIndex = 1,
            activeWordIndex = 1,
            highlightMode = HighlightMode.OFF,
            sentenceHighlightColor = sentColor,
            wordHighlightColor = wordColor,
        )
        assertTrue(off.spanStyles.isEmpty())
    }

    @Test
    fun findSentenceAtOffsetMapsTapToCorrectSentence() {
        val chapter = "Kalimat pertama. Kalimat kedua."
        val segments = TextProcessor.chunkChapter(chapter)
        val paragraph = groupSegmentsIntoParagraphs(chapter, segments).first()

        assertEquals(0, findSentenceAtOffset(paragraph, 3))
        assertEquals(1, findSentenceAtOffset(paragraph, 20))
    }

    @Test
    fun computeBookProgressPercentAndPrefsHelpersWork() {
        assertEquals(0, computeBookProgressPercent(0, 2, 0, 10))
        assertEquals(50, computeBookProgressPercent(1, 2, 0, 10))
        assertEquals(100, computeBookProgressPercent(1, 2, 9, 10))

        assertEquals(14, ReaderPrefs.clampFontSize(8))
        assertEquals(28, ReaderPrefs.clampFontSize(40))
        assertEquals(0.75f, ReaderPrefs.clampSpeed(0.2f), 0.001f)
        assertEquals(2.0f, ReaderPrefs.clampSpeed(3.0f), 0.001f)

        assertEquals(TuturThemeMode.SEPIA, ReaderPreferencesRepository.parseEnum("INVALID", TuturThemeMode.SEPIA))
        assertEquals(ReaderFont.JAKARTA_SANS, ReaderPreferencesRepository.parseEnum("JAKARTA_SANS", ReaderFont.LITERATA))

        assertEquals("1.0x", formatSpeed(1.0f))
        assertEquals("0.75x", formatSpeed(0.75f))
        assertEquals("1.5x", formatSpeed(1.5f))
    }
}
