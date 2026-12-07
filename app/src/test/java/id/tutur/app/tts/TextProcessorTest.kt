package id.tutur.app.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TextProcessorTest {

    @Test
    fun normalizeIndonesianAbbreviationsSymbolsAndCurrency() {
        val raw = "Buku yg dibeli dgn harga Rp15.000 — diskon 50%, hlm. 12 tsb dll."
        val normalized = TextProcessor.normalizeForTts(raw)

        assertTrue("Expected 'yang', got: $normalized", normalized.contains("yang"))
        assertTrue("Expected 'dengan', got: $normalized", normalized.contains("dengan"))
        assertTrue("Expected 'lima belas ribu rupiah', got: $normalized", normalized.contains("lima belas ribu rupiah"))
        assertTrue("Expected '50 persen', got: $normalized", normalized.contains("50 persen"))
        assertTrue("Expected 'halaman 12', got: $normalized", normalized.contains("halaman 12"))
        assertTrue("Expected 'tersebut', got: $normalized", normalized.contains("tersebut"))
        assertTrue("Expected 'dan lain-lain', got: $normalized", normalized.contains("dan lain-lain"))
        assertFalse("Em-dash should be normalized", normalized.contains("—"))
    }

    @Test
    fun numberToIndonesianHandlesKeyValues() {
        assertEquals("nol", TextProcessor.numberToIndonesian(0))
        assertEquals("sebelas", TextProcessor.numberToIndonesian(11))
        assertEquals("seratus dua puluh lima", TextProcessor.numberToIndonesian(125))
        assertEquals("seribu lima ratus", TextProcessor.numberToIndonesian(1_500))
        assertEquals("dua juta lima ratus ribu", TextProcessor.numberToIndonesian(2_500_000))
    }

    @Test
    fun chunkChapterPreservesOffsetsAndParagraphBoundaries() {
        val chapter = """
            Dr. Arman membeli kopi seharga Rp15.000 di stasiun. Ia lalu duduk tenang!

            Paragraf kedua dimulai di sini? Ya, benar sekali.
        """.trimIndent()

        val segments = TextProcessor.chunkChapter(chapter)

        assertEquals(4, segments.size)
        for (seg in segments) {
            assertEquals(seg.text, chapter.substring(seg.startChar, seg.endChar))
        }
        assertEquals("Dr. Arman membeli kopi seharga Rp15.000 di stasiun.", segments[0].text)
        assertFalse(segments[0].isParagraphEnd)
        assertEquals("Ia lalu duduk tenang!", segments[1].text)
        assertTrue(segments[1].isParagraphEnd)
        assertEquals("Paragraf kedua dimulai di sini?", segments[2].text)
        assertFalse(segments[2].isParagraphEnd)
        assertEquals("Ya, benar sekali.", segments[3].text)
        assertTrue(segments[3].isParagraphEnd)
    }

    @Test
    fun fastStartSplitsLongFirstSentenceAtClauseBoundary() {
        val longSentence = "Ketika hujan mulai turun di ujung pelabuhan tua itu, Raka membuka buku saku lusuh yang selalu dibawanya setiap sore."
        val segment = TextProcessor.chunkChapter(longSentence).first()

        val pieces = TextProcessor.splitForFastStart(segment)

        assertEquals(2, pieces.size)
        assertFalse(pieces[0].isSentenceEnd)
        assertTrue(pieces[1].isSentenceEnd)
        assertEquals(0, pieces[0].wordStartIndex)
        assertEquals(pieces[0].wordEndIndex, pieces[1].wordStartIndex)
        assertTrue(pieces[0].text.endsWith(","))
    }

    @Test
    fun fastStartKeepsShortSentenceIntact() {
        val shortSentence = "Pagi ini angin bertiup pelan, membawa aroma kopi."
        val segment = TextProcessor.chunkChapter(shortSentence).first()

        val pieces = TextProcessor.splitForFastStart(segment)

        assertEquals(1, pieces.size)
        assertTrue(pieces[0].isSentenceEnd)
    }

    @Test
    fun weightedWordTimingsGiveMoreDurationToPunctuatedWords() {
        val timings = TextProcessor.estimateWordTimings("Satu, dua tiga.")

        assertEquals(3, timings.size)
        assertEquals(0f, timings.first().startFraction, 0.0001f)
        assertEquals(1f, timings.last().endFraction, 0.0001f)

        val commaWordDur = timings[0].endFraction - timings[0].startFraction
        val plainWordDur = timings[1].endFraction - timings[1].startFraction
        val periodWordDur = timings[2].endFraction - timings[2].startFraction

        assertTrue("Word with comma should weigh more than plain word", commaWordDur > plainWordDur)
        assertTrue("Word with period should weigh more than plain word", periodWordDur > plainWordDur)

        assertEquals(0, TextProcessor.findWordIndexAt(timings, 0.0f))
        assertEquals(2, TextProcessor.findWordIndexAt(timings, 0.99f))
    }

    @Test
    fun parseWavPcm16DecodesValidWavAndRejectsCorruptInput() {
        val pcm = shortArrayOf(0, 16384, -16384, 32767)
        val wav = buildMono16BitWav(sampleRate = 22050, samples = pcm)

        val parsed = parseWavPcm16(wav)
        assertNotNull(parsed)
        assertEquals(22050, parsed!!.sampleRate)
        assertEquals(4, parsed.samples.size)
        assertEquals(0f, parsed.samples[0], 0.001f)
        assertEquals(0.5f, parsed.samples[1], 0.001f)
        assertEquals(-0.5f, parsed.samples[2], 0.001f)

        assertNull(parseWavPcm16("not a wav".toByteArray()))
    }

    private fun buildMono16BitWav(sampleRate: Int, samples: ShortArray): ByteArray {
        val dataSize = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(1) // mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray())
        buf.putInt(dataSize)
        for (s in samples) buf.putShort(s)
        return buf.array()
    }
}
