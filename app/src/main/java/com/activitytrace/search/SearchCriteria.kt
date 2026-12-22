package com.activitytrace.search

import java.util.Locale

/**
 * Everything that decides whether a captured item matches the current search:
 * the raw text the user typed plus the filter chips.
 *
 * Search results and statistics both consume the *same* [SearchCriteria], so a
 * count can never disagree with the search it describes.
 */
data class SearchCriteria(
    val rawQuery: String = "",
    val contentType: String? = null,
    val appPackage: String? = null,
    val dateRange: Pair<Long, Long>? = null,
    val bookmarkedOnly: Boolean = false,
)

/**
 * [SearchCriteria] after the raw query has been parsed into its FTS5 match
 * expression and effective filters.
 *
 * - [keywords]/[phrases] are empty when the query has no positive keyword
 *   component (browsing the recent list, or a filter-only query such as
 *   `type:notification`).
 * - [matchQuery] is the FTS5 `MATCH` expression for the positive terms; it is
 *   blank when the keywords dissolve into nothing (for example a bare `*`),
 *   which means "no matches".
 * - [excludedMatchQuery] is the FTS5 expression of everything the user
 *   prefixed with `-`; it is applied as a SQL `NOT IN` filter so it never has
 *   to form a syntactically valid standalone MATCH expression.
 */
data class ResolvedSearchCriteria(
    val keywords: List<String> = emptyList(),
    val phrases: List<String> = emptyList(),
    val matchQuery: String = "",
    val excludedMatchQuery: String = "",
    val contentType: String? = null,
    val appPackage: String? = null,
    val timeRange: Pair<Long, Long>? = null,
    val bookmarkedOnly: Boolean = false,
) {
    /** Whether the search has a positive keyword component at all. */
    val hasKeywordComponent: Boolean get() = keywords.isNotEmpty() || phrases.isNotEmpty()

    /** Whether anything is excluded with `-term` / `-"phrase"`. */
    val hasExclusion: Boolean get() = excludedMatchQuery.isNotBlank()

    /** Keyword component present but unusable (e.g. `*`): nothing can match. */
    val matchesNothing: Boolean get() = hasKeywordComponent && matchQuery.isBlank()

    /** True when no filter narrows the query. */
    val hasAnyFilter: Boolean
        get() = contentType != null || appPackage != null || timeRange != null ||
            bookmarkedOnly || hasExclusion
}

/**
 * Turns user-facing [SearchCriteria] into the single resolved definition used
 * by both the paged result query and the statistics aggregates. Query parsing
 * and filter precedence live here and nowhere else.
 */
object SearchCriteriaResolver {

    /** Explicit UI filters win over filters written inside the query text. */
    fun resolve(criteria: SearchCriteria): ResolvedSearchCriteria {
        val parsed = QueryParser.parse(criteria.rawQuery)
        return ResolvedSearchCriteria(
            keywords = parsed.keywords,
            phrases = parsed.phrases,
            matchQuery = matchQueryFor(parsed.keywords, parsed.phrases),
            excludedMatchQuery = exclusionQueryFor(parsed.excludedKeywords, parsed.excludedPhrases),
            contentType = criteria.contentType ?: parsed.typeFilter,
            appPackage = criteria.appPackage ?: parsed.appFilter,
            timeRange = criteria.dateRange ?: parsed.timeRange,
            bookmarkedOnly = criteria.bookmarkedOnly,
        )
    }

    /**
     * Builds the FTS5 MATCH expression for the parsed positive terms, or an
     * empty string when every term dissolves into nothing (for example a bare
     * `*`). An empty result means "no matches".
     */
    fun matchQueryFor(keywords: List<String>, phrases: List<String> = emptyList()): String =
        (keywords.map { it.replace("*", "") }.filter { it.isNotBlank() }.map { ftsToken(it) } +
            phrases.map { phraseToken(it) })
            .filter { it.isNotBlank() }
            .joinToString(" ")

    /**
     * Builds the FTS5 expression for excluded terms. It is only ever used inside
     * a `NOT IN (SELECT rowid ... MATCH ?)` subquery, never as a standalone
     * MATCH expression (a leading `NOT` would be invalid FTS5).
     */
    fun exclusionQueryFor(
        excludedKeywords: List<String>,
        excludedPhrases: List<String> = emptyList(),
    ): String = matchQueryFor(excludedKeywords, excludedPhrases)

    /** An exact phrase: quoted, without the implicit prefix marker. */
    private fun phraseToken(phrase: String): String {
        val words = phrase.split(Regex("\\s+")).filter { word -> word.any { it.isLetterOrDigit() } }
        if (words.isEmpty()) return ""
        return "\"" + words.joinToString(" ").replace("\"", "\"\"") + "\""
    }

    /**
     * Maps a single search keyword to an FTS5 MATCH token. Every keyword gets
     * an implicit prefix marker so bare input (`chat`) finds partial words
     * (`chatterbox`) — the same mechanism that makes `whats` find WhatsApp
     * instead of silently returning nothing. Tokens containing FTS5 operators
     * or operator keywords (AND, OR, NOT, NEAR) are quoted with double quotes —
     * quoting is also a natural way to search literal punctuation and keeps
     * operator words (`or`) from being parsed as operators. The prefix marker
     * is applied outside the quotes (`"c++"*`).
     */
    private fun ftsToken(token: String): String {
        val lower = token.lowercase(Locale.ROOT)
        val isPlainWord = token.all { it.isLetterOrDigit() || it == '_' } && lower !in FTS_OPERATORS
        return if (isPlainWord) {
            token + "*"
        } else {
            "\"" + token.replace("\"", "\"\"") + "\"*"
        }
    }

    val FTS_OPERATORS = setOf("and", "or", "not", "near")
}
