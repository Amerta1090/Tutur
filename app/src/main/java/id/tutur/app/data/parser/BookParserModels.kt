package id.tutur.app.data.parser

data class ParsedChapter(
    val title: String,
    val contentText: String,
)

data class ParsedBook(
    val title: String,
    val author: String,
    val format: String,
    val chapters: List<ParsedChapter>,
)

class BookParseException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

private val WORD_REGEX = Regex("\\S+")

internal fun countWords(chapters: List<ParsedChapter>): Int =
    chapters.sumOf { WORD_REGEX.findAll(it.contentText).count() }

internal fun cleanFallbackTitle(rawName: String): String =
    rawName.substringAfterLast('/')
        .substringBeforeLast('.')
        .replace('_', ' ')
        .trim()
        .ifBlank { "Buku Tanpa Judul" }
