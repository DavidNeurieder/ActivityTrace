package com.activitytrace.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class SearchHistoryTest {

    @Test
    fun `record adds newest query first`() {
        val result = SearchHistory.record(emptyList(), "hello")

        assertEquals(listOf("hello"), result)
    }

    @Test
    fun `record trims and ignores blank`() {
        val result = SearchHistory.record(listOf("hello"), "   ")

        assertEquals(listOf("hello"), result)
    }

    @Test
    fun `record dedupes case insensitively and moves to front`() {
        val result = SearchHistory.record(listOf("Hello", "world"), "hello")

        assertEquals(listOf("hello", "world"), result)
    }

    @Test
    fun `record caps to max entries`() {
        val existing = (1..20).map { "q$it" }

        val result = SearchHistory.record(existing, "new", maxEntries = 20)

        assertEquals(20, result.size)
        assertEquals("new", result.first())
        assertTrue("q20" !in result)
    }

    @Test
    fun `remove deletes matching query case insensitively`() {
        val result = SearchHistory.remove(listOf("Hello", "world"), "hello")

        assertEquals(listOf("world"), result)
    }

    @Test
    fun `write and read round trip`() {
        val entries = listOf("one", "two", "three")

        val raw = SearchHistory.write(entries)

        assertEquals(entries, SearchHistory.read(raw))
    }

    @Test
    fun `read ignores invalid data`() {
        assertEquals(emptyList<String>(), SearchHistory.read("not json"))
        assertEquals(emptyList<String>(), SearchHistory.read(null))
    }
}
