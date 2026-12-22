package com.activitytrace.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryParserTest {

    @Test
    fun `empty input returns empty keywords and no filters`() {
        val result = QueryParser.parse("")
        assertTrue(result.keywords.isEmpty())
        assertNull(result.appFilter)
        assertNull(result.typeFilter)
        assertNull(result.timeRange)
    }

    @Test
    fun `single keyword`() {
        val result = QueryParser.parse("hello")
        assertEquals(listOf("hello"), result.keywords)
    }

    @Test
    fun `multiple keywords`() {
        val result = QueryParser.parse("hello world test")
        assertEquals(listOf("hello", "world", "test"), result.keywords)
    }

    @Test
    fun `today sets timeRange`() {
        val result = QueryParser.parse("hello today")
        assertEquals(listOf("hello"), result.keywords)
        assertNotNull(result.timeRange)
        val (start, end) = result.timeRange!!
        assertTrue(start < end)
    }

    @Test
    fun `yesterday sets timeRange`() {
        val result = QueryParser.parse("yesterday")
        assertTrue(result.keywords.isEmpty())
        assertNotNull(result.timeRange)
        val (start, end) = result.timeRange!!
        assertTrue(start < end)
    }

    @Test
    fun `last week sets timeRange`() {
        val result = QueryParser.parse("last week")
        assertTrue(result.keywords.isEmpty())
        assertNotNull(result.timeRange)
        val (start, end) = result.timeRange!!
        assertTrue(start < end)
    }

    @Test
    fun `this week sets timeRange`() {
        val result = QueryParser.parse("this week")
        assertTrue(result.keywords.isEmpty())
        assertNotNull(result.timeRange)
        val (start, end) = result.timeRange!!
        assertTrue(start < end)
    }

    @Test
    fun `bare month name is keyword not timeRange`() {
        val result = QueryParser.parse("january")
        assertEquals(listOf("january"), result.keywords)
        assertNull(result.timeRange)
    }

    @Test
    fun `bare month abbreviation is keyword not timeRange`() {
        val result = QueryParser.parse("jan")
        assertEquals(listOf("jan"), result.keywords)
        assertNull(result.timeRange)
    }

    @Test
    fun `month name with day sets timeRange`() {
        val result = QueryParser.parse("january 15")
        assertTrue(result.keywords.isEmpty())
        assertNotNull(result.timeRange)
        val (start, end) = result.timeRange!!
        assertTrue(start < end)
    }

    @Test
    fun `month name with day and year sets timeRange`() {
        val result = QueryParser.parse("january 15, 2025")
        assertTrue(result.keywords.isEmpty())
        assertNotNull(result.timeRange)
        val (start, end) = result.timeRange!!
        assertTrue(start < end)
    }

    @Test
    fun `all month names are keywords`() {
        val months = listOf("january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december")
        for (month in months) {
            val result = QueryParser.parse(month)
            assertEquals("$month should be a keyword", listOf(month), result.keywords)
            assertNull("$month should not set timeRange", result.timeRange)
        }
    }

    @Test
    fun `all month abbreviations are keywords`() {
        val abbrs = listOf("jan", "feb", "mar", "apr", "jun", "jul",
            "aug", "sep", "sept", "oct", "nov", "dec")
        for (abbr in abbrs) {
            val result = QueryParser.parse(abbr)
            assertEquals("$abbr should be a keyword", listOf(abbr), result.keywords)
            assertNull("$abbr should not set timeRange", result.timeRange)
        }
    }

    @Test
    fun `in filter extracts appPackage`() {
        val result = QueryParser.parse("in:com.example.app")
        assertEquals("com.example.app", result.appFilter)
        assertTrue(result.keywords.isEmpty())
    }

    @Test
    fun `in filter with keywords`() {
        val result = QueryParser.parse("in:com.example.app hello")
        assertEquals("com.example.app", result.appFilter)
        assertEquals(listOf("hello"), result.keywords)
    }

    @Test
    fun `type filter extracts contentType`() {
        val result = QueryParser.parse("type:notification")
        assertEquals("notification", result.typeFilter)
    }

    @Test
    fun `type filter with keywords`() {
        val result = QueryParser.parse("type:screenshot test")
        assertEquals("screenshot", result.typeFilter)
        assertEquals(listOf("test"), result.keywords)
    }

    @Test
    fun `mixed filters and keywords`() {
        val result = QueryParser.parse("in:com.test type:alert urgent today")
        assertEquals("com.test", result.appFilter)
        assertEquals("alert", result.typeFilter)
        assertEquals(listOf("urgent"), result.keywords)
        assertNotNull(result.timeRange)
    }

    @Test
    fun `last standalone is kept as keyword`() {
        val result = QueryParser.parse("last")
        assertEquals(listOf("last"), result.keywords)
        assertNull(result.timeRange)
    }

    @Test
    fun `this standalone is kept as keyword`() {
        val result = QueryParser.parse("this")
        assertEquals(listOf("this"), result.keywords)
        assertNull(result.timeRange)
    }

    @Test
    fun `case insensitive parsing`() {
        val result = QueryParser.parse("Today In:App Type:Alert")
        assertEquals("app", result.appFilter)
        assertEquals("alert", result.typeFilter)
        assertTrue(result.keywords.isEmpty())
        assertNotNull(result.timeRange)
    }

    @Test
    fun `multiple words with today`() {
        val result = QueryParser.parse("meeting notes today")
        assertEquals(listOf("meeting", "notes"), result.keywords)
        assertNotNull(result.timeRange)
    }

    @Test
    fun `last week with keyword`() {
        val result = QueryParser.parse("project last week")
        assertEquals(listOf("project"), result.keywords)
        assertNotNull(result.timeRange)
    }

    @Test
    fun `whitespace handling`() {
        val result = QueryParser.parse("  hello   world  ")
        assertEquals(listOf("hello", "world"), result.keywords)
    }

    @Test
    fun `timeRange start is before end`() {
        val result = QueryParser.parse("today")
        val (start, end) = result.timeRange!!
        assertTrue("start $start should be < end $end", start < end)
    }

    @Test
    fun `query longer than budget is truncated`() {
        val longInput = "hello " + "x".repeat(QueryParser.MAX_QUERY_LENGTH * 2)
        val result = QueryParser.parse(longInput)
        assertTrue(result.keywords.contains("hello"))
        assertTrue(
            "input should be truncated to at most ${QueryParser.MAX_QUERY_LENGTH} chars",
            result.keywords.joinToString(" ").length <= QueryParser.MAX_QUERY_LENGTH,
        )
    }

    @Test
    fun `more terms than budget keeps only the first terms`() {
        val result = QueryParser.parse((1..200).joinToString(" "))
        assertEquals(QueryParser.MAX_TERMS, result.keywords.size)
        assertEquals("1", result.keywords.first())
        assertEquals(QueryParser.MAX_TERMS.toString(), result.keywords.last())
    }

    @Test
    fun `filters survive a length-bounded query`() {
        val result = QueryParser.parse("type:notification today " + "z".repeat(QueryParser.MAX_QUERY_LENGTH * 2))
        assertEquals("notification", result.typeFilter)
        assertNotNull(result.timeRange)
        assertTrue(result.keywords.all { it.all { c -> c == 'z' } })
    }

    @Test
    fun `exact budget length input parses fully`() {
        val exact = "hello " + "x".repeat(QueryParser.MAX_QUERY_LENGTH - 6)
        val result = QueryParser.parse(exact)
        assertTrue(result.keywords.contains("hello"))
    }

    @Test
    fun `bare in prefix sets no app filter`() {
        val result = QueryParser.parse("in:")
        assertNull(result.appFilter)
        assertTrue(result.keywords.isEmpty())
    }

    @Test
    fun `bare type prefix sets no type filter`() {
        val result = QueryParser.parse("type:")
        assertNull(result.typeFilter)
        assertTrue(result.keywords.isEmpty())
    }

    @Test
    fun `wildcard characters become keywords`() {
        val result = QueryParser.parse("***")
        assertEquals(listOf("***"), result.keywords)
    }

    @Test
    fun `empty quotes are ignored`() {
        val result = QueryParser.parse("\"\"\"")
        assertTrue(result.keywords.isEmpty())
        assertTrue(result.phrases.isEmpty())
    }

    @Test
    fun `unclosed quote consumes the rest as a phrase`() {
        val result = QueryParser.parse("\"unclosed quote")
        assertTrue(result.keywords.isEmpty())
        assertEquals(listOf("unclosed quote"), result.phrases)
    }

    @Test
    fun `lone quote is ignored`() {
        val result = QueryParser.parse("\"")
        assertTrue(result.keywords.isEmpty())
        assertTrue(result.phrases.isEmpty())
    }

    @Test
    fun `parentheses become keywords`() {
        val result = QueryParser.parse("(paren) foo")
        assertEquals(listOf("(paren)", "foo"), result.keywords)
    }

    @Test
    fun `in filter combined with yesterday`() {
        val result = QueryParser.parse("in:signal yesterday")
        assertEquals("signal", result.appFilter)
        assertTrue(result.keywords.isEmpty())
        assertNotNull(result.timeRange)
    }

    @Test
    fun `type file with keyword`() {
        val result = QueryParser.parse("type:file invoice")
        assertEquals("page", result.typeFilter)
        assertEquals(listOf("invoice"), result.keywords)
    }

    @Test
    fun `double quotes around words become an exact phrase`() {
        val result = QueryParser.parse("\"tracking number\"")
        assertTrue(result.keywords.isEmpty())
        assertEquals(listOf("tracking number"), result.phrases)
    }

    @Test
    fun `mixed operator words stay keywords`() {
        val result = QueryParser.parse("and or not near")
        assertEquals(listOf("and", "or", "not", "near"), result.keywords)
    }

    @Test
    fun `quoted phrase is an exact phrase not a keyword`() {
        val result = QueryParser.parse("hello \"tracking number\"")

        assertEquals(listOf("hello"), result.keywords)
        assertEquals(listOf("tracking number"), result.phrases)
    }

    @Test
    fun `filters inside quotes are not applied`() {
        val result = QueryParser.parse("\"in:signal type:notification\"")

        assertNull(result.appFilter)
        assertNull(result.typeFilter)
        assertTrue(result.keywords.isEmpty())
        assertEquals(listOf("in:signal type:notification"), result.phrases)
    }

    @Test
    fun `excluded keyword is not a positive keyword`() {
        val result = QueryParser.parse("hello -spam")

        assertEquals(listOf("hello"), result.keywords)
        assertEquals(listOf("spam"), result.excludedKeywords)
    }

    @Test
    fun `excluded phrase is not a positive phrase`() {
        val result = QueryParser.parse("-\"tracking number\"")

        assertTrue(result.phrases.isEmpty())
        assertEquals(listOf("tracking number"), result.excludedPhrases)
    }

    @Test
    fun `excluded filter-like word is excluded text not a filter`() {
        val result = QueryParser.parse("-today -in:signal")

        assertNull(result.timeRange)
        assertNull(result.appFilter)
        assertEquals(listOf("today", "in:signal"), result.excludedKeywords)
    }

    @Test
    fun `after sets an absolute lower bound`() {
        val result = QueryParser.parse("after:2026-12-01")

        assertTrue(result.keywords.isEmpty())
        val (start, end) = result.timeRange!!
        assertEquals(epochMillis(2026, 12, 1), start)
        assertEquals(Long.MAX_VALUE, end)
    }

    @Test
    fun `before sets an exclusive absolute upper bound`() {
        val result = QueryParser.parse("before:2026-12-20")

        val (start, end) = result.timeRange!!
        assertEquals(Long.MIN_VALUE, start)
        assertEquals(epochMillis(2026, 12, 20) - 1, end)
    }

    @Test
    fun `after and before combine into one range`() {
        val result = QueryParser.parse("after:2026-12-01 before:2026-12-20")

        val (start, end) = result.timeRange!!
        assertEquals(epochMillis(2026, 12, 1), start)
        assertEquals(epochMillis(2026, 12, 20) - 1, end)
    }

    @Test
    fun `absolute bounds intersect a relative range`() {
        val result = QueryParser.parse("today after:2000-01-01")

        val (start, _) = result.timeRange!!
        val todayStart = QueryParser.parse("today").timeRange!!.first
        assertEquals(todayStart, start)
    }

    @Test
    fun `invalid date filter stays a keyword`() {
        val result = QueryParser.parse("after:not-a-date")

        assertNull(result.timeRange)
        assertEquals(listOf("after:not-a-date"), result.keywords)
    }

    @Test
    fun `month name inside a phrase is not a date`() {
        val result = QueryParser.parse("\"january 15\"")

        assertNull(result.timeRange)
        assertEquals(listOf("january 15"), result.phrases)
    }

    private fun epochMillis(year: Int, month: Int, day: Int): Long =
        java.time.LocalDate.of(year, month, day)
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

}
