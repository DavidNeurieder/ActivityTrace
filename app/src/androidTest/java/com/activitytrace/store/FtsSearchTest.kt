package com.activitytrace.store

import androidx.test.core.app.ApplicationProvider
import com.activitytrace.model.CapturedItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FtsSearchTest {

    private val dao = ActivityTraceDatabase.getInstance(ApplicationProvider.getApplicationContext()).captureDao()

    @Before
    fun setUp() = runBlocking {
        // The app database is shared by all instrumented classes; start clean so
        // exact-match assertions do not depend on execution order.
        dao.getAllItems().forEach { dao.delete(it) }
    }

    @After
    fun tearDown() = runBlocking {
        dao.getAllItems().forEach { dao.delete(it) }
    }

    @Test
    fun `fts_matches_full_words_but_not_prefixes_or_substrings`() = runBlocking {
        insertAll(
            item("kitchen baking adventure", "com.food", "screen", 1),
            item("bake a cake", "com.food", "screen", 2),
            item("shaking a cocktail", "com.bar", "screen", 3),
        )

        val results = dao.searchFtsCandidates(matchQuery = "bake").first()
        val texts = results.map { it.item.text }

        assertTrue("expected exact bake docs to match", texts.contains("bake a cake"))
        assertTrue("expected prefix baking not to match", !texts.contains("kitchen baking adventure"))
        assertTrue("expected shaking not to match as substring", !texts.contains("shaking a cocktail"))
    }

    @Test
    fun `fts_applies_type_filter`() = runBlocking {
        insertAll(
            item("important meeting", "com.test", "screen", 1),
            item("important meeting", "com.test", "notification", 2),
        )

        val results = dao.searchFtsCandidates(matchQuery = "meeting", contentType = "notification").first()

        assertEquals(listOf("important meeting"), results.map { it.item.text })
        assertEquals(listOf("notification"), results.map { it.item.contentType })
    }

    @Test
    fun `fts_applies_app_package_filter`() = runBlocking {
        insertAll(
            item("quarterly report", "com.acme", "screen", 1),
            item("quarterly report", "com.competitor", "screen", 2),
        )

        val results = dao.searchFtsCandidates(matchQuery = "report", appPackage = "com.acme").first()

        assertEquals(listOf("com.acme"), results.map { it.item.appPackage })
    }

    @Test
    fun `fts_orders_candidates_by_bm25_relevance`() = runBlocking {
        insertAll(
            item("pizza restaurant in Munich", "com.food", "screen", 1000),
            item("something unrelated", "com.other", "screen", 1001),
            item("pizza", "com.food", "screen", 1002),
            item("pizza pizza pizza", "com.food", "screen", 1003),
        )

        val candidates = dao.searchFtsCandidates(matchQuery = "pizza").first()

        val texts = candidates.map { it.item.text }
        assertEquals(
            "repeated-term doc should rank first, then singleton matches",
            listOf("pizza pizza pizza", "pizza", "pizza restaurant in Munich"),
            texts,
        )
        assertTrue("unrelated doc must not match", !texts.contains("something unrelated"))
    }

    @Test
    fun `fts_recent_pool_orders_by_timestamp_desc`() = runBlocking {
        insertAll(
            item("sync one", "com.sync", "screen", 1),
            item("sync two", "com.sync", "screen", 2),
            item("sync three", "com.sync", "screen", 3),
        )

        val candidates = dao.searchFtsRecentCandidates(matchQuery = "sync").first()

        assertEquals(
            listOf("sync three", "sync two", "sync one"),
            candidates.map { it.item.text },
        )
    }

    @Test
    fun `fts_recent_pool_applies_filters_and_limit`() = runBlocking {
        insertAll(
            item("meeting notes one", "com.test", "screen", 1),
            item("meeting notes two", "com.test", "notification", 2),
            item("meeting notes three", "com.test", "screen", 3),
            item("meeting notes four", "com.test", "screen", 4),
        )

        val candidates = dao.searchFtsRecentCandidates(
            matchQuery = "meeting",
            contentType = "screen",
            limit = 2,
        ).first()

        assertEquals(
            listOf("meeting notes four", "meeting notes three"),
            candidates.map { it.item.text },
        )
    }

    @Test
    fun `fts_excludes_rows_matching_the_exclusion_expression`() = runBlocking {
        insertAll(
            item("meeting with spam link", "com.mail", "notification", 1),
            item("meeting notes", "com.mail", "notification", 2),
        )

        val results = dao.searchFtsCandidates(matchQuery = "meeting", excludeQuery = "spam*").first()

        assertEquals(listOf("meeting notes"), results.map { it.item.text })
    }

    @Test
    fun `fts_phrase_matches_exact_token_sequence`() = runBlocking {
        insertAll(
            item("tracking number 123", "com.dhl", "notification", 1),
            item("number tracking", "com.dhl", "notification", 2),
        )

        val results = dao.searchFtsCandidates(matchQuery = "\"tracking number\"").first()

        assertEquals(listOf("tracking number 123"), results.map { it.item.text })
    }

    @Test
    fun `recent_excluding_page_omits_excluded_rows_and_pages`() = runBlocking {
        insertAll(
            item("keep newest", "com.a", "screen", 5),
            item("spam newest", "com.a", "screen", 4),
            item("keep older", "com.a", "screen", 3),
            item("spam older", "com.a", "screen", 2),
            item("keep oldest", "com.a", "screen", 1),
        )

        val firstPage = dao.recentExcludingPagedQuery(
            contentType = null,
            appPackage = null,
            timeRange = null,
            excludeQuery = "spam*",
            queryLimit = 2,
            queryOffset = 0,
        ).first()
        val secondPage = dao.recentExcludingPagedQuery(
            contentType = null,
            appPackage = null,
            timeRange = null,
            excludeQuery = "spam*",
            queryLimit = 2,
            queryOffset = 2,
        ).first()

        assertEquals(listOf("keep newest", "keep older"), firstPage.map { it.text })
        assertEquals(listOf("keep oldest"), secondPage.map { it.text })
    }

    @Test
    fun `fts_weighting_favors_app_name_over_text`() = runBlocking {
        insertAll(
            itemWithAppName(text = "solo", appPackage = "com.dhl", appName = "battery", contentType = "screen", timestamp = 1),
            item("battery", "com.text", "screen", 2),
        )

        val candidates = dao.searchFtsCandidates(matchQuery = "battery").first()

        assertEquals(
            "two-fold app_name weight must outrank an equal single text hit",
            listOf("solo", "battery"),
            candidates.map { it.item.text },
        )
    }

    private suspend fun insertAll(vararg items: CapturedItem) {
        items.forEach { dao.insert(it) }
    }

    // Retention cleanup deletes anything older than the configured window, so
    // fixtures must be recent; the offset keeps their relative order intact.
    private val baseTimestamp = System.currentTimeMillis() - 1_000_000L

    private fun item(
        text: String,
        appPackage: String,
        contentType: String,
        timestamp: Long,
    ) = CapturedItem(
        text = text,
        appPackage = appPackage,
        contentType = contentType,
        timestamp = baseTimestamp + timestamp,
        contentHash = ContentHasher.hash(appPackage, contentType, text),
    )

    private fun itemWithAppName(
        text: String,
        appPackage: String,
        appName: String,
        contentType: String,
        timestamp: Long,
    ) = CapturedItem(
        text = text,
        appPackage = appPackage,
        appName = appName,
        contentType = contentType,
        timestamp = baseTimestamp + timestamp,
        contentHash = ContentHasher.hash(appPackage, contentType, text),
    )
}
