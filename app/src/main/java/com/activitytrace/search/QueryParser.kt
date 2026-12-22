package com.activitytrace.search

import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.Month
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale

/**
 * Result of parsing the raw query text.
 *
 * - [keywords] are plain positive terms (FTS prefix matching).
 * - [phrases] are quoted positive phrases (exact token sequence).
 * - [excludedKeywords] / [excludedPhrases] come from `-term` / `-"phrase"`.
 */
data class ParsedQuery(
    val keywords: List<String>,
    val appFilter: String? = null,
    val typeFilter: String? = null,
    val timeRange: Pair<Long, Long>? = null,
    val phrases: List<String> = emptyList(),
    val excludedKeywords: List<String> = emptyList(),
    val excludedPhrases: List<String> = emptyList(),
)

object QueryParser {

    /** Longest query the parser will accept; anything beyond this is truncated. */
    const val MAX_QUERY_LENGTH: Int = 512

    /** Maximum number of search terms retained per category (positive/excluded). */
    const val MAX_TERMS: Int = 32

    private data class QueryToken(
        val text: String,
        val excluded: Boolean = false,
        val phrase: Boolean = false,
    )

    private val contentTypeSynonyms = mapOf(
        "notification" to "notification", "notif" to "notification",
        "notifications" to "notification",
        "screen" to "screen", "screens" to "screen",
        "accessibility" to "screen", "access" to "screen",
        "page" to "page", "pages" to "page",
        "folder" to "page", "folders" to "page",
        "document" to "page", "documents" to "page", "file" to "page", "files" to "page",
    )

    private val months: Map<String, Int> = run {
        val map = mutableMapOf<String, Int>()
        val locale = Locale.getDefault()
        for (m in Month.entries) {
            map[m.getDisplayName(TextStyle.FULL, locale).lowercase(Locale.ROOT)] = m.value - 1
            map[m.getDisplayName(TextStyle.SHORT, locale).lowercase(Locale.ROOT)] = m.value - 1
        }
        for (m in Month.entries) {
            map[m.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase(Locale.ROOT)] = m.value - 1
            map[m.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase(Locale.ROOT)] = m.value - 1
        }
        map.toMap()
    }

    fun parse(input: String): ParsedQuery {
        if (input.isBlank()) return ParsedQuery(keywords = emptyList())
        val boundedInput = input.take(MAX_QUERY_LENGTH)
        val tokens = tokenize(boundedInput.lowercase(Locale.ROOT))

        val keywords = mutableListOf<String>()
        val phrases = mutableListOf<String>()
        val excludedKeywords = mutableListOf<String>()
        val excludedPhrases = mutableListOf<String>()
        var appFilter: String? = null
        var typeFilter: String? = null
        var relativeRange: Pair<Long, Long>? = null
        var absoluteStart: Long? = null
        var absoluteEnd: Long? = null
        val skipIndices = mutableSetOf<Int>()

        for (i in tokens.indices) {
            if (i in skipIndices) continue
            val token = tokens[i]

            if (token.excluded) {
                if (token.phrase) excludedPhrases.add(token.text)
                else excludedKeywords.add(token.text)
                continue
            }
            if (token.phrase) {
                phrases.add(token.text)
                continue
            }

            val word = token.text
            when {
                word.startsWith("in:") -> {
                    val value = word.removePrefix("in:")
                    if (value.isNotBlank()) appFilter = value
                }
                word.startsWith("type:") -> {
                    var value = word.removePrefix("type:")
                    if (value.isNotBlank()) {
                        value = contentTypeSynonyms[value] ?: value
                        typeFilter = value
                    }
                }
                word.startsWith("after:") -> {
                    val range = dateRange(word.removePrefix("after:"))
                    if (range != null) {
                        absoluteStart = maxOf(absoluteStart ?: Long.MIN_VALUE, range.first)
                    } else {
                        keywords.add(word)
                    }
                }
                word.startsWith("before:") -> {
                    val range = dateRange(word.removePrefix("before:"))
                    if (range != null) {
                        // Exclusive upper bound: "before:2026-12-20" ends at the
                        // last millisecond of 2026-12-19.
                        absoluteEnd = minOf(absoluteEnd ?: Long.MAX_VALUE, range.first - 1)
                    } else {
                        keywords.add(word)
                    }
                }
                word == "today" -> relativeRange = dayRange(0)
                word == "yesterday" -> relativeRange = dayRange(1)
                word == "last" && plainWordAt(tokens, i + 1) == "week" -> {
                    relativeRange = weekRange(1)
                    skipIndices.add(i + 1)
                }
                word == "this" && plainWordAt(tokens, i + 1) == "week" -> {
                    relativeRange = weekRange(0)
                    skipIndices.add(i + 1)
                }
                months.containsKey(word) -> {
                    val candidate = plainWordAt(tokens, i + 1)?.removeSuffix(",")
                    val d = candidate?.toIntOrNull()
                    if (d != null && d in 1..31) {
                        var year = Calendar.getInstance().get(Calendar.YEAR)
                        skipIndices.add(i + 1)
                        val yearCandidate = plainWordAt(tokens, i + 2)
                        val y = yearCandidate?.toIntOrNull()
                        if (y != null && y in 2000..2100) {
                            year = y
                            skipIndices.add(i + 2)
                        }
                        relativeRange = singleDayRange(year, months[word]!!, d)
                    } else {
                        keywords.add(word)
                    }
                }
                else -> keywords.add(word)
            }
        }

        return ParsedQuery(
            keywords = keywords.take(MAX_TERMS),
            appFilter = appFilter,
            typeFilter = typeFilter,
            timeRange = combineRanges(relativeRange, absoluteStart, absoluteEnd),
            phrases = phrases.take(MAX_TERMS),
            excludedKeywords = excludedKeywords.take(MAX_TERMS),
            excludedPhrases = excludedPhrases.take(MAX_TERMS),
        )
    }

    /**
     * Splits the query into words and quoted phrases. A leading `-` marks the
     * next word/phrase as excluded. Unterminated quotes consume the rest of the
     * input as a phrase, which keeps malformed input harmless.
     */
    private fun tokenize(input: String): List<QueryToken> {
        val tokens = mutableListOf<QueryToken>()
        var i = 0
        while (i < input.length) {
            while (i < input.length && input[i].isWhitespace()) i++
            if (i >= input.length) break

            var excluded = false
            if (input[i] == '-' && i + 1 < input.length && !input[i + 1].isWhitespace()) {
                excluded = true
                i++
            }

            if (i < input.length && input[i] == '"') {
                i++
                val start = i
                while (i < input.length && input[i] != '"') i++
                val phrase = input.substring(start, i).trim()
                if (i < input.length) i++ // closing quote
                if (phrase.isNotEmpty()) {
                    tokens.add(QueryToken(text = phrase, excluded = excluded, phrase = true))
                }
            } else {
                val start = i
                while (i < input.length && !input[i].isWhitespace()) i++
                val word = input.substring(start, i)
                if (word.isNotEmpty()) {
                    tokens.add(QueryToken(text = word, excluded = excluded))
                }
            }
        }
        return tokens
    }

    private fun plainWordAt(tokens: List<QueryToken>, index: Int): String? =
        tokens.getOrNull(index)?.takeIf { !it.excluded && !it.phrase }?.text

    /** Start (inclusive) and end (exclusive) of an ISO `YYYY-MM-DD` day, or null. */
    private fun dateRange(value: String): Pair<Long, Long>? {
        return try {
            val date = LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE)
            val zone = ZoneId.systemDefault()
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            start to end
        } catch (_: Exception) {
            null
        }
    }

    private fun combineRanges(
        relative: Pair<Long, Long>?,
        after: Long?,
        before: Long?,
    ): Pair<Long, Long>? {
        if (relative == null && after == null && before == null) return null
        val start = maxOf(relative?.first ?: Long.MIN_VALUE, after ?: Long.MIN_VALUE)
        val end = minOf(relative?.second ?: Long.MAX_VALUE, before ?: Long.MAX_VALUE)
        // An impossible range (start > end) matches nothing, which is the
        // honest result of contradictory bounds such as "today before:2000-01-01".
        return start to end
    }

    private fun dayRange(daysAgo: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val end = cal.timeInMillis
        return start to end
    }

    private fun weekRange(weeksAgo: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.WEEK_OF_YEAR, -weeksAgo)
        val start = cal.timeInMillis
        cal.add(Calendar.WEEK_OF_YEAR, 1)
        val end = cal.timeInMillis
        return start to end
    }

    private fun singleDayRange(year: Int, month: Int, day: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        cal.set(year, month, day, 0, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val end = cal.timeInMillis
        return start to end
    }
}
