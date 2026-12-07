package id.tutur.app.tts

import kotlin.math.max

data class SentenceSegment(
    val index: Int,
    val text: String,
    val normalizedText: String,
    val startChar: Int,
    val endChar: Int,
    val isParagraphEnd: Boolean,
)

data class FastStartPiece(
    val text: String,
    val normalizedText: String,
    val wordStartIndex: Int,
    val wordEndIndex: Int,
    val isSentenceEnd: Boolean,
)

data class WordTiming(
    val wordIndex: Int,
    val word: String,
    val startCharInSentence: Int,
    val endCharInSentence: Int,
    val startFraction: Float,
    val endFraction: Float,
)

object TextProcessor {

    private const val FAST_START_MIN_WORDS = 15
    private const val FAST_START_CLAUSE_MIN_WORD = 5
    private const val FAST_START_CLAUSE_MAX_WORD = 12
    private const val MAX_SENTENCE_WORDS = 28

    private val NON_BREAKING_ABBREVS = setOf(
        "dll", "dsb", "dst", "dkk", "hlm", "hal", "no", "dr", "prof",
        "tn", "ny", "bpk", "sdr", "ir", "rp", "st", "mr", "mrs", "ms",
    )

    private val WORD_REGEX = Regex("\\S+")
    private val RUPIAH_REGEX = Regex("""(?i)\bRp\.?\s*(\d{1,3}(?:\.\d{3})+|\d+)(?:,00)?\b""")
    private val PERCENT_REGEX = Regex("""(\d+(?:,\d+)?)%""")
    private val THOUSANDS_REGEX = Regex("""(?<!\d)(\d{1,3}(?:\.\d{3})+)(?!\d)""")
    private val MULTI_SPACE_REGEX = Regex("""[ \t]+""")
    private val MULTI_COMMA_REGEX = Regex("""\s*,\s*(?:,\s*)+""")

    private val ABBREV_REPLACEMENTS: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)\byg\b""") to "yang",
        Regex("""(?i)\bdgn\b""") to "dengan",
        Regex("""(?i)\bdg\b""") to "dengan",
        Regex("""(?i)\btsb\b""") to "tersebut",
        Regex("""(?i)\bdll\.?(?=\s|$|[,;:!?])""") to "dan lain-lain",
        Regex("""(?i)\bdsb\.?(?=\s|$|[,;:!?])""") to "dan sebagainya",
        Regex("""(?i)\bdst\.?(?=\s|$|[,;:!?])""") to "dan seterusnya",
        Regex("""(?i)\bdkk\.?(?=\s|$|[,;:!?])""") to "dan kawan-kawan",
        Regex("""(?i)\b(?:hlm|hal)\.(?=\s|\d|$)""") to "halaman ",
        Regex("""(?i)\butk\b""") to "untuk",
        Regex("""(?i)\bsdh\b""") to "sudah",
        Regex("""(?i)\bblm\b""") to "belum",
        Regex("""(?i)\btdk\b""") to "tidak",
    )

    fun normalizeForTts(text: String): String {
        if (text.isBlank()) return ""
        var out = text
            .replace('“', '"')
            .replace('”', '"')
            .replace('„', '"')
            .replace('«', '"')
            .replace('»', '"')
            .replace('‘', '\'')
            .replace('’', '\'')
            .replace("—", ", ")
            .replace("–", ", ")
            .replace(" & ", " dan ")

        out = RUPIAH_REGEX.replace(out) { m ->
            val digits = m.groupValues[1].replace(".", "")
            val value = digits.toLongOrNull()
            if (value != null) "${numberToIndonesian(value)} rupiah" else m.value
        }

        out = PERCENT_REGEX.replace(out) { m -> "${m.groupValues[1]} persen" }

        out = THOUSANDS_REGEX.replace(out) { m ->
            val value = m.groupValues[1].replace(".", "").toLongOrNull()
            if (value != null) numberToIndonesian(value) else m.value
        }

        for ((pattern, replacement) in ABBREV_REPLACEMENTS) {
            out = pattern.replace(out, replacement)
        }

        out = out
            .replace('"', ' ')
            .replace(MULTI_COMMA_REGEX, ", ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return out
    }

    fun chunkChapter(chapterText: String): List<SentenceSegment> {
        if (chapterText.isBlank()) return emptyList()

        val segments = mutableListOf<SentenceSegment>()
        val n = chapterText.length
        var pos = 0

        while (pos < n) {
            while (pos < n && chapterText[pos].isWhitespace()) pos++
            if (pos >= n) break

            var paraEnd = pos
            while (paraEnd < n && chapterText[paraEnd] != '\n') paraEnd++

            val paraSlices = splitParagraphIntoSlices(chapterText, pos, paraEnd)
            paraSlices.forEachIndexed { idx, (sliceStart, sliceEnd) ->
                val raw = chapterText.substring(sliceStart, sliceEnd)
                val normalized = normalizeForTts(raw)
                if (normalized.isNotEmpty()) {
                    segments += SentenceSegment(
                        index = segments.size,
                        text = raw,
                        normalizedText = normalized,
                        startChar = sliceStart,
                        endChar = sliceEnd,
                        isParagraphEnd = idx == paraSlices.lastIndex,
                    )
                }
            }
            pos = paraEnd + 1
        }
        return segments
    }

    fun splitForFastStart(segment: SentenceSegment): List<FastStartPiece> {
        val words = WORD_REGEX.findAll(segment.text).toList()
        if (words.isEmpty()) return emptyList()
        if (words.size <= FAST_START_MIN_WORDS) {
            return listOf(
                FastStartPiece(
                    text = segment.text,
                    normalizedText = segment.normalizedText,
                    wordStartIndex = 0,
                    wordEndIndex = words.size,
                    isSentenceEnd = true,
                ),
            )
        }

        val minIdx = (FAST_START_CLAUSE_MIN_WORD - 1).coerceAtMost(words.lastIndex)
        val maxIdx = (FAST_START_CLAUSE_MAX_WORD - 1).coerceAtMost(words.lastIndex - 1)
        var splitWordIdx = -1
        var splitCharEnd = -1

        for (i in minIdx..maxIdx) {
            val token = words[i].value
            val lastChar = token.lastOrNull()
            if (lastChar == ',' || lastChar == ';' || lastChar == ':' || lastChar == '—') {
                splitWordIdx = i
                splitCharEnd = words[i].range.last + 1
                break
            }
            val nextToken = words.getOrNull(i + 1)?.value
            if (nextToken == "—" || nextToken == "–") {
                splitWordIdx = i + 1
                splitCharEnd = words[i + 1].range.last + 1
                break
            }
        }

        if (splitWordIdx == -1 || splitCharEnd >= segment.text.length) {
            return listOf(
                FastStartPiece(
                    text = segment.text,
                    normalizedText = segment.normalizedText,
                    wordStartIndex = 0,
                    wordEndIndex = words.size,
                    isSentenceEnd = true,
                ),
            )
        }

        val headRaw = segment.text.substring(0, splitCharEnd).trim()
        val tailRaw = segment.text.substring(splitCharEnd).trim()
        val headNorm = normalizeForTts(headRaw)
        val tailNorm = normalizeForTts(tailRaw)

        if (headNorm.isEmpty() || tailNorm.isEmpty()) {
            return listOf(
                FastStartPiece(
                    text = segment.text,
                    normalizedText = segment.normalizedText,
                    wordStartIndex = 0,
                    wordEndIndex = words.size,
                    isSentenceEnd = true,
                ),
            )
        }

        val headWordCount = splitWordIdx + 1
        return listOf(
            FastStartPiece(
                text = headRaw,
                normalizedText = headNorm,
                wordStartIndex = 0,
                wordEndIndex = headWordCount,
                isSentenceEnd = false,
            ),
            FastStartPiece(
                text = tailRaw,
                normalizedText = tailNorm,
                wordStartIndex = headWordCount,
                wordEndIndex = words.size,
                isSentenceEnd = true,
            ),
        )
    }

    // shortcut: weighted estimation, upgrade to ForcedAligner if millisecond-exact word sync needed
    fun estimateWordTimings(sentenceText: String): List<WordTiming> {
        val matches = WORD_REGEX.findAll(sentenceText).toList()
        if (matches.isEmpty()) return emptyList()

        val weights = FloatArray(matches.size)
        var totalWeight = 0f

        for (i in matches.indices) {
            val token = matches[i].value
            val cleanLen = token.count { it.isLetterOrDigit() }
            var weight = max(2, cleanLen).toFloat()
            val trailingPunct = token.trimEnd('"', '”', '\'', '’', ')').lastOrNull()
            weight += when (trailingPunct) {
                ',' -> 3.5f
                ';', ':' -> 4.5f
                '.', '!', '?' -> 5.0f
                else -> 0f
            }
            weights[i] = weight
            totalWeight += weight
        }

        if (totalWeight <= 0f) return emptyList()

        val timings = ArrayList<WordTiming>(matches.size)
        var cumulative = 0f
        for (i in matches.indices) {
            val m = matches[i]
            val startFrac = cumulative / totalWeight
            cumulative += weights[i]
            val endFrac = if (i == matches.lastIndex) 1f else cumulative / totalWeight
            timings += WordTiming(
                wordIndex = i,
                word = m.value,
                startCharInSentence = m.range.first,
                endCharInSentence = m.range.last + 1,
                startFraction = startFrac,
                endFraction = endFrac,
            )
        }
        return timings
    }

    fun findWordIndexAt(timings: List<WordTiming>, fraction: Float): Int {
        if (timings.isEmpty()) return 0
        val clamped = fraction.coerceIn(0f, 1f)
        for (timing in timings) {
            if (clamped < timing.endFraction) return timing.wordIndex
        }
        return timings.last().wordIndex
    }

    internal fun numberToIndonesian(n: Long): String {
        if (n < 0) return "minus ${numberToIndonesian(-n)}"
        if (n == 0L) return "nol"
        val units = arrayOf(
            "", "satu", "dua", "tiga", "empat", "lima",
            "enam", "tujuh", "delapan", "sembilan", "sepuluh", "sebelas",
        )
        return when {
            n < 12 -> units[n.toInt()]
            n < 20 -> "${units[(n - 10).toInt()]} belas"
            n < 100 -> buildNumber(units[(n / 10).toInt()], "puluh", n % 10)
            n < 200 -> buildNumber("seratus", "", n - 100)
            n < 1_000 -> buildNumber(units[(n / 100).toInt()], "ratus", n % 100)
            n < 2_000 -> buildNumber("seribu", "", n - 1_000)
            n < 1_000_000 -> buildNumber(numberToIndonesian(n / 1_000), "ribu", n % 1_000)
            n < 1_000_000_000 -> buildNumber(numberToIndonesian(n / 1_000_000), "juta", n % 1_000_000)
            n < 1_000_000_000_000 -> buildNumber(numberToIndonesian(n / 1_000_000_000), "miliar", n % 1_000_000_000)
            else -> n.toString()
        }
    }

    private fun buildNumber(prefix: String, scale: String, remainder: Long): String {
        val head = if (scale.isEmpty()) prefix else "$prefix $scale"
        return if (remainder == 0L) head else "$head ${numberToIndonesian(remainder)}"
    }

    private fun splitParagraphIntoSlices(text: String, paraStart: Int, paraEnd: Int): List<Pair<Int, Int>> {
        val rawSentences = mutableListOf<Pair<Int, Int>>()
        var start = paraStart
        var i = paraStart

        while (i < paraEnd) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?') {
                // Skip consecutive punctuation (e.g. "..." or "?!")
                var endPunct = i
                while (endPunct + 1 < paraEnd && (text[endPunct + 1] == '.' || text[endPunct + 1] == '!' || text[endPunct + 1] == '?')) {
                    endPunct++
                }

                val isDecimalOrThousands = ch == '.' &&
                    i > paraStart && text[i - 1].isDigit() &&
                    endPunct + 1 < paraEnd && text[endPunct + 1].isDigit()

                val isAbbreviation = ch == '.' && endPunct == i && isAbbreviationBefore(text, paraStart, i)

                if (!isDecimalOrThousands && !isAbbreviation) {
                    var sliceEnd = endPunct + 1
                    while (sliceEnd < paraEnd && text[sliceEnd] in CLOSING_QUOTES) {
                        sliceEnd++
                    }
                    val followedByBoundary = sliceEnd >= paraEnd || text[sliceEnd].isWhitespace()
                    if (followedByBoundary) {
                        val trimmed = trimRange(text, start, sliceEnd)
                        if (trimmed != null) rawSentences += trimmed
                        start = sliceEnd
                        while (start < paraEnd && text[start].isWhitespace()) start++
                        i = start
                        continue
                    }
                }
                i = endPunct + 1
            } else {
                i++
            }
        }

        if (start < paraEnd) {
            val trimmed = trimRange(text, start, paraEnd)
            if (trimmed != null) rawSentences += trimmed
        }

        // Split overly long sentences at clause boundaries to prevent high synthesis latency
        val result = mutableListOf<Pair<Int, Int>>()
        for (slice in rawSentences) {
            splitLongSlice(text, slice.first, slice.second, result)
        }
        return result
    }

    private fun splitLongSlice(
        text: String,
        start: Int,
        end: Int,
        out: MutableList<Pair<Int, Int>>,
    ) {
        val sub = text.substring(start, end)
        val words = WORD_REGEX.findAll(sub).toList()
        if (words.size <= MAX_SENTENCE_WORDS) {
            out += start to end
            return
        }

        val targetIdx = words.size / 2
        var bestSplitIdx = -1
        var bestDist = Int.MAX_VALUE
        for (idx in 6 until words.size - 5) {
            val last = words[idx].value.lastOrNull()
            if (last == ',' || last == ';' || last == ':' || last == '—') {
                val dist = kotlin.math.abs(idx - targetIdx)
                if (dist < bestDist) {
                    bestDist = dist
                    bestSplitIdx = idx
                }
            }
        }

        if (bestSplitIdx == -1) {
            out += start to end
            return
        }

        val cutOffset = start + words[bestSplitIdx].range.last + 1
        val left = trimRange(text, start, cutOffset)
        val right = trimRange(text, cutOffset, end)
        if (left != null) splitLongSlice(text, left.first, left.second, out)
        if (right != null) splitLongSlice(text, right.first, right.second, out)
    }

    private fun isAbbreviationBefore(text: String, paraStart: Int, dotIndex: Int): Boolean {
        var wordStart = dotIndex - 1
        while (wordStart >= paraStart && text[wordStart].isLetter()) {
            wordStart--
        }
        val token = text.substring(wordStart + 1, dotIndex)
        if (token.isEmpty()) return false
        if (token.length == 1 && token[0].isUpperCase()) return true
        return token.lowercase() in NON_BREAKING_ABBREVS
    }

    private fun trimRange(text: String, start: Int, end: Int): Pair<Int, Int>? {
        var s = start
        var e = end
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        return if (s < e) s to e else null
    }

    private val CLOSING_QUOTES = charArrayOf('"', '”', '\'', '’', ')', ']')
}
