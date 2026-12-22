package com.activitytrace.store

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.activitytrace.model.CapturedItem
import com.activitytrace.search.ResolvedSearchCriteria
import com.activitytrace.search.SearchCandidate
import com.activitytrace.search.SearchConfig
import com.activitytrace.search.StatisticsWindow
import kotlinx.coroutines.flow.Flow

@Dao
interface CaptureDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: CapturedItem): Long

    @Delete
    suspend fun delete(item: CapturedItem)

    @Update
    suspend fun update(item: CapturedItem)

    @Query("SELECT COUNT(*) FROM captured_items WHERE metadata = :metadata")
    suspend fun countByMetadata(metadata: String): Int

    @Query("SELECT * FROM captured_items ORDER BY timestamp DESC LIMIT 100")
    fun recentItems(): Flow<List<CapturedItem>>

    @Query("SELECT * FROM captured_items WHERE content_type = :contentType ORDER BY timestamp DESC LIMIT 100")
    fun recentItemsFiltered(contentType: String): Flow<List<CapturedItem>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<CapturedItem>): List<Long>

    @Query("SELECT text, timestamp, app_package FROM captured_items")
    suspend fun getAllItemKeys(): List<ItemKey>

    data class ItemKey(
        val text: String,
        val timestamp: Long,
        @ColumnInfo(name = "app_package") val appPackage: String,
    )

    @Query("SELECT * FROM captured_items ORDER BY timestamp DESC")
    suspend fun getAllItems(): List<CapturedItem>

    @Query("SELECT * FROM captured_items ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentItems(limit: Int): List<CapturedItem>

    @Query("DELETE FROM captured_items WHERE timestamp < :cutoff AND is_bookmarked = 0")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM captured_items WHERE app_package = :appPackage")
    suspend fun deleteByAppPackage(appPackage: String)

    @Query("DELETE FROM captured_items WHERE demo_dataset_id = :datasetId")
    suspend fun deleteByDemoDatasetId(datasetId: String): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE demo_dataset_id = :datasetId")
    suspend fun countByDemoDatasetId(datasetId: String): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE demo_dataset_id = :datasetId")
    fun demoCountFlow(datasetId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM captured_items WHERE demo_dataset_id IS NOT NULL")
    suspend fun countAllDemoRecords(): Int

    /**
     * Paged recent-items query used by the main window. This is a plain BoundMethod
     * [androidx.room.Query] Flow rather than a RawQuery so that Room's invalidation
     * tracker re-emits the list whenever rows change — the main window must refresh
     * live after demo generation or a new capture, without an app restart.
     */
    @Query(
        """
        SELECT * FROM captured_items
        WHERE (:contentType IS NULL OR content_type LIKE '%' || :contentType || '%')
          AND (:appPackage IS NULL OR (app_package LIKE '%' || :appPackage || '%' OR app_name LIKE '%' || :appPackage || '%'))
          AND (:startTime IS NULL OR timestamp >= :startTime)
          AND (:endTime IS NULL OR timestamp <= :endTime)
        ORDER BY timestamp DESC
        LIMIT :queryLimit OFFSET :queryOffset
        """,
    )
    fun recentPagedQuery(
        contentType: String?,
        appPackage: String?,
        startTime: Long?,
        endTime: Long?,
        queryLimit: Long,
        queryOffset: Long,
    ): Flow<List<CapturedItem>>

    @RawQuery(observedEntities = [CapturedItem::class])
    fun recentRaw(query: SupportSQLiteQuery): Flow<List<CapturedItem>>

    /**
     * Browse-mode page that also applies the `-term` exclusions. Used when the
     * query has no positive keyword component but does exclude something, so
     * there is no FTS5 MATCH expression for the outer query.
     */
    fun recentExcludingPagedQuery(
        contentType: String?,
        appPackage: String?,
        timeRange: Pair<Long, Long>?,
        excludeQuery: String,
        queryLimit: Long,
        queryOffset: Long,
    ): Flow<List<CapturedItem>> {
        val (where, params) = filterWhere(
            matchQuery = null,
            timeRange = timeRange,
            contentType = contentType,
            appPackage = appPackage,
            excludeQuery = excludeQuery,
        )
        params.add(queryLimit)
        params.add(queryOffset)
        val sql = "SELECT * FROM captured_items$where " +
            "ORDER BY captured_items.timestamp DESC LIMIT ? OFFSET ?"
        return recentRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    @RawQuery(observedEntities = [CapturedItem::class])
    fun searchLikeRaw(query: SupportSQLiteQuery): Flow<List<CapturedItem>>

    @RawQuery(observedEntities = [CapturedItem::class])
    fun searchCandidatesRaw(query: SupportSQLiteQuery): Flow<List<SearchCandidate>>

    /**
     * Retrieves the best [limit] BM25 candidates for an FTS5 [matchQuery].
     *
     * Candidates come back ordered by the weighted BM25 score
     * (`bm25(text=1.0, app_name=2.0)`), lowest first — that is the raw
     * relevance signal for [SearchRanker]. Recency based re-ranking happens
     * after this DAO call. The weights live in [SearchConfig], which must stay
     * consistent between this query and the rest of the pipeline.
     */
    fun searchFtsCandidates(
        matchQuery: String,
        timeRange: Pair<Long, Long>? = null,
        contentType: String? = null,
        appPackage: String? = null,
        limit: Long = SearchConfig.BM25_CANDIDATE_LIMIT.toLong(),
        excludeQuery: String? = null,
    ): Flow<List<SearchCandidate>> {
        val (whereClause, params) = ftsWhere(matchQuery, timeRange, contentType, appPackage, excludeQuery)
        params.add(limit)

        val sql = """
            $FTS_CANDIDATE_SELECT
            $whereClause
            ORDER BY bm25_score
            LIMIT ?
        """.trimIndent()

        return searchCandidatesRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    /**
     * Retrieves the [limit] most recent records matching the same FTS5
     * [matchQuery] and filters as the BM25 pool. This second pool guarantees a
     * freshly captured item that ranks outside the BM25 top-N can still
     * participate in ranking.
     */
    fun searchFtsRecentCandidates(
        matchQuery: String,
        timeRange: Pair<Long, Long>? = null,
        contentType: String? = null,
        appPackage: String? = null,
        limit: Long = SearchConfig.RECENT_CANDIDATE_LIMIT.toLong(),
        excludeQuery: String? = null,
    ): Flow<List<SearchCandidate>> {
        val (whereClause, params) = ftsWhere(matchQuery, timeRange, contentType, appPackage, excludeQuery)
        params.add(limit)

        val sql = """
            $FTS_CANDIDATE_SELECT
            $whereClause
            ORDER BY captured_items.timestamp DESC
            LIMIT ?
        """.trimIndent()

        return searchCandidatesRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    private fun ftsWhere(
        matchQuery: String,
        timeRange: Pair<Long, Long>?,
        contentType: String?,
        appPackage: String?,
        excludeQuery: String? = null,
    ): Pair<String, MutableList<Any>> =
        filterWhere(matchQuery, timeRange, contentType, appPackage, excludeQuery = excludeQuery)

    /**
     * The single WHERE builder shared by the paged result queries and the
     * statistics aggregates, so both always filter on exactly the same rows.
     * [matchQuery] is null when the search has no keyword component.
     */
    private fun filterWhere(
        matchQuery: String?,
        timeRange: Pair<Long, Long>?,
        contentType: String?,
        appPackage: String?,
        bookmarkedOnly: Boolean = false,
        excludeQuery: String? = null,
    ): Pair<String, MutableList<Any>> {
        val conditions = mutableListOf<String>()
        val params = mutableListOf<Any>()

        if (matchQuery != null) {
            if (matchQuery.isBlank()) {
                // Keywords dissolved into nothing (e.g. a bare `*`): no row can match.
                conditions.add("0")
            } else {
                conditions.add("captured_items_fts MATCH ?")
                params.add(matchQuery)
            }
        }
        if (!excludeQuery.isNullOrBlank()) {
            // Exclusions are a separate set difference rather than part of the
            // MATCH expression: a standalone "-term" query has no valid FTS5
            // left-hand side, and this keeps results and statistics identical.
            conditions.add(
                "captured_items.id NOT IN (SELECT rowid FROM captured_items_fts WHERE captured_items_fts MATCH ?)",
            )
            params.add(excludeQuery)
        }
        if (bookmarkedOnly) {
            conditions.add("captured_items.is_bookmarked = 1")
        }
        if (timeRange != null) {
            conditions.add("captured_items.timestamp BETWEEN ? AND ?")
            params.add(timeRange.first)
            params.add(timeRange.second)
        }
        if (contentType != null) {
            conditions.add("captured_items.content_type LIKE ?")
            params.add("%$contentType%")
        }
        if (appPackage != null) {
            conditions.add("(captured_items.app_package LIKE ? OR captured_items.app_name LIKE ?)")
            params.add("%$appPackage%")
            params.add("%$appPackage%")
        }

        val where = if (conditions.isEmpty()) "" else " WHERE ${conditions.joinToString(" AND ")}"
        return where to params
    }

    companion object {
        private val FTS_CANDIDATE_SELECT =
            """
            SELECT captured_items.*, bm25(captured_items_fts, ${SearchConfig.FTS_TEXT_WEIGHT}, ${SearchConfig.FTS_APP_NAME_WEIGHT}) AS bm25_score
            FROM captured_items
            JOIN captured_items_fts ON captured_items.id = captured_items_fts.rowid
            """.trimIndent()
    }

    fun searchLike(
        patterns: List<String>,
        timeRange: Pair<Long, Long>? = null,
        contentType: String? = null,
        appPackage: String? = null,
    ): Flow<List<CapturedItem>> {
        return searchLikePaged(patterns, timeRange, contentType, appPackage, limit = Long.MAX_VALUE, offset = 0)
    }

    fun searchLikePaged(
        patterns: List<String>,
        timeRange: Pair<Long, Long>? = null,
        contentType: String? = null,
        appPackage: String? = null,
        limit: Long,
        offset: Long,
    ): Flow<List<CapturedItem>> {
        val conditions = mutableListOf<String>()
        val params = mutableListOf<Any>()

        if (patterns.isNotEmpty()) {
            val textConditions = patterns.joinToString(" AND ") { "(text LIKE ? OR app_name LIKE ?)" }
            conditions.add("($textConditions)")
            patterns.forEach { p ->
                params.add(p)
                params.add(p)
            }
        }

        if (timeRange != null) {
            conditions.add("timestamp BETWEEN ? AND ?")
            params.add(timeRange.first)
            params.add(timeRange.second)
        }
        if (contentType != null) {
            conditions.add("content_type LIKE ?")
            params.add("%$contentType%")
        }
        if (appPackage != null) {
            conditions.add("(app_package LIKE ? OR app_name LIKE ?)")
            params.add("%$appPackage%")
            params.add("%$appPackage%")
        }

        val whereClause = if (conditions.isNotEmpty()) " WHERE ${conditions.joinToString(" AND ")}" else ""
        params.add(limit)
        params.add(offset)

        val sql = """
            SELECT * FROM captured_items$whereClause
            ORDER BY timestamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()

        return searchLikeRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    /**
     * Statistics: aggregates over *every* row matching the search criteria.
     *
     * These deliberately have no `LIMIT` — the paged result queries cap their
     * candidate pools and page size, and none of that may leak into a count.
     * The [observedEntities] declaration keeps them live: Room re-runs each
     * aggregate when `captured_items` changes.
     */
    @RawQuery(observedEntities = [CapturedItem::class])
    fun statisticsSummaryRaw(query: SupportSQLiteQuery): Flow<StatisticsSummary>

    @RawQuery(observedEntities = [CapturedItem::class])
    fun statisticsAppCountsRaw(query: SupportSQLiteQuery): Flow<List<AppCount>>

    @RawQuery(observedEntities = [CapturedItem::class])
    fun statisticsDailyCountsRaw(query: SupportSQLiteQuery): Flow<List<DateCount>>

    @RawQuery(observedEntities = [CapturedItem::class])
    fun statisticsContentTypesRaw(query: SupportSQLiteQuery): Flow<List<ContentTypeCount>>

    @RawQuery(observedEntities = [CapturedItem::class])
    fun statisticsHourlyCountsRaw(query: SupportSQLiteQuery): Flow<List<HourCount>>

    @RawQuery(observedEntities = [CapturedItem::class])
    fun statisticsDayOfWeekCountsRaw(query: SupportSQLiteQuery): Flow<List<DayOfWeekCount>>

    /** Total / today / week / yesterday / previous week and the timestamp span. */
    fun statisticsSummary(
        criteria: ResolvedSearchCriteria,
        window: StatisticsWindow,
    ): Flow<StatisticsSummary> {
        val (whereClause, whereParams) = statisticsWhere(criteria)
        val params = mutableListOf<Any>(
            window.todayStart,
            window.weekStart,
            window.yesterdayStart,
            window.todayStart,
            window.prevWeekStart,
            window.weekStart,
        )
        params.addAll(whereParams)

        val sql = """
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN captured_items.timestamp >= ? THEN 1 ELSE 0 END), 0) AS today,
                   COALESCE(SUM(CASE WHEN captured_items.timestamp >= ? THEN 1 ELSE 0 END), 0) AS week,
                   COALESCE(SUM(CASE WHEN captured_items.timestamp >= ? AND captured_items.timestamp < ? THEN 1 ELSE 0 END), 0) AS yesterday,
                   COALESCE(SUM(CASE WHEN captured_items.timestamp >= ? AND captured_items.timestamp < ? THEN 1 ELSE 0 END), 0) AS prev_week,
                   MIN(captured_items.timestamp) AS first_timestamp,
                   MAX(captured_items.timestamp) AS last_timestamp
            ${statisticsFrom(criteria)}
            $whereClause
        """.trimIndent()

        return statisticsSummaryRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    /** Every matching app, most active first. */
    fun statisticsAppCounts(criteria: ResolvedSearchCriteria): Flow<List<AppCount>> {
        val params = statisticsWhere(criteria).second
        val sql = """
            SELECT captured_items.app_package AS app_package, COUNT(*) AS count
            ${statisticsFrom(criteria)}
            ${statisticsWhere(criteria).first}
            GROUP BY captured_items.app_package
            ORDER BY count DESC, captured_items.app_package
        """.trimIndent()
        return statisticsAppCountsRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    /**
     * Matching items per local calendar day, oldest first, limited to the most
     * recent [limit] days that actually contain matches.
     */
    fun statisticsDailyCounts(criteria: ResolvedSearchCriteria, limit: Int): Flow<List<DateCount>> {
        val params = statisticsWhere(criteria).second
        params.add(limit)
        val sql = """
            SELECT strftime('%Y-%m-%d', captured_items.timestamp / 1000, 'unixepoch', 'localtime') AS date,
                   COUNT(*) AS count
            ${statisticsFrom(criteria)}
            ${statisticsWhere(criteria).first}
            GROUP BY date
            ORDER BY date DESC
            LIMIT ?
        """.trimIndent()
        return statisticsDailyCountsRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    /** Matching items per content type. */
    fun statisticsContentTypes(criteria: ResolvedSearchCriteria): Flow<List<ContentTypeCount>> {
        val params = statisticsWhere(criteria).second
        val sql = """
            SELECT captured_items.content_type AS content_type, COUNT(*) AS count
            ${statisticsFrom(criteria)}
            ${statisticsWhere(criteria).first}
            GROUP BY captured_items.content_type
            ORDER BY count DESC, captured_items.content_type
        """.trimIndent()
        return statisticsContentTypesRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    /** Matching items per local hour of day. */
    fun statisticsHourlyCounts(criteria: ResolvedSearchCriteria): Flow<List<HourCount>> {
        val params = statisticsWhere(criteria).second
        val sql = """
            SELECT CAST(strftime('%H', captured_items.timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) AS hour,
                   COUNT(*) AS count
            ${statisticsFrom(criteria)}
            ${statisticsWhere(criteria).first}
            GROUP BY hour
            ORDER BY hour
        """.trimIndent()
        return statisticsHourlyCountsRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    /** Matching items per local day of week (0 = Sunday, matching the UI). */
    fun statisticsDayOfWeekCounts(criteria: ResolvedSearchCriteria): Flow<List<DayOfWeekCount>> {
        val params = statisticsWhere(criteria).second
        val sql = """
            SELECT CAST(strftime('%w', captured_items.timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) AS dow,
                   COUNT(*) AS count
            ${statisticsFrom(criteria)}
            ${statisticsWhere(criteria).first}
            GROUP BY dow
            ORDER BY dow
        """.trimIndent()
        return statisticsDayOfWeekCountsRaw(SimpleSQLiteQuery(sql, params.toTypedArray()))
    }

    private fun statisticsFrom(criteria: ResolvedSearchCriteria): String =
        if (criteria.hasKeywordComponent) {
            "FROM captured_items JOIN captured_items_fts ON captured_items.id = captured_items_fts.rowid"
        } else {
            "FROM captured_items"
        }

    private fun statisticsWhere(criteria: ResolvedSearchCriteria): Pair<String, MutableList<Any>> =
        filterWhere(
            matchQuery = if (criteria.hasKeywordComponent) criteria.matchQuery else null,
            timeRange = criteria.timeRange,
            contentType = criteria.contentType,
            appPackage = criteria.appPackage,
            bookmarkedOnly = criteria.bookmarkedOnly,
            excludeQuery = criteria.excludedMatchQuery.ifBlank { null },
        )

    @Query("UPDATE captured_items SET is_bookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: Long, bookmarked: Boolean)

    @Query("SELECT * FROM captured_items WHERE is_bookmarked = 1 ORDER BY timestamp DESC LIMIT 100")
    fun bookmarkedItems(): Flow<List<CapturedItem>>

    @Query("SELECT app_package, COUNT(*) as count FROM captured_items GROUP BY app_package ORDER BY count DESC LIMIT 15")
    suspend fun topApps(): List<AppCount>

    @Query("SELECT strftime('%Y-%m-%d', timestamp/1000, 'unixepoch') as date, COUNT(*) as count FROM captured_items GROUP BY date ORDER BY date DESC LIMIT 30")
    suspend fun dailyCounts(): List<DateCount>

    @Query("SELECT COUNT(*) FROM captured_items")
    suspend fun totalCount(): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE timestamp > :since")
    suspend fun countSince(since: Long): Int

    @Query("SELECT id, text, app_package, content_type FROM captured_items WHERE content_hash IS NULL ORDER BY id LIMIT :limit")
    suspend fun getNullHashBatch(limit: Int): List<HashBatchRow>

    @Query("UPDATE captured_items SET content_hash = :hash WHERE id = :id AND content_hash IS NULL")
    suspend fun setContentHash(id: Long, hash: String): Int

    data class HashBatchRow(
        val id: Long,
        val text: String,
        @ColumnInfo(name = "app_package") val appPackage: String,
        @ColumnInfo(name = "content_type") val contentType: String,
    )

    @Query("SELECT app_package, COUNT(*) as count FROM captured_items WHERE (:contentType IS NULL OR content_type = :contentType) GROUP BY app_package ORDER BY count DESC LIMIT 15")
    suspend fun topApps(contentType: String?): List<AppCount>

    @Query("SELECT strftime('%Y-%m-%d', timestamp/1000, 'unixepoch') as date, COUNT(*) as count FROM captured_items WHERE (:contentType IS NULL OR content_type = :contentType) GROUP BY date ORDER BY date DESC LIMIT :limit")
    suspend fun dailyCounts(contentType: String?, limit: Int = 7): List<DateCount>

    @Query("SELECT COUNT(*) FROM captured_items WHERE (:contentType IS NULL OR content_type = :contentType)")
    suspend fun totalCount(contentType: String?): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE timestamp > :since AND (:contentType IS NULL OR content_type = :contentType)")
    suspend fun countSince(since: Long, contentType: String?): Int

    @Query("SELECT strftime('%Y-%m-%d', timestamp/1000, 'unixepoch') as date, COUNT(*) as count FROM captured_items WHERE app_package = :appPackage AND (:contentType IS NULL OR content_type = :contentType) GROUP BY date ORDER BY date DESC LIMIT :limit")
    suspend fun dailyCountsByApp(appPackage: String, contentType: String?, limit: Int = 7): List<DateCount>

    @Query("SELECT COUNT(*) FROM captured_items WHERE app_package = :appPackage AND (:contentType IS NULL OR content_type = :contentType)")
    suspend fun totalCountByApp(appPackage: String, contentType: String?): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE app_package = :appPackage AND timestamp > :since AND (:contentType IS NULL OR content_type = :contentType)")
    suspend fun countSinceByApp(appPackage: String, since: Long, contentType: String?): Int

    @Query("SELECT content_type, COUNT(*) as count FROM captured_items GROUP BY content_type")
    suspend fun contentTypeBreakdown(): List<ContentTypeCount>

    @Query("SELECT content_type, COUNT(*) as count FROM captured_items WHERE app_package = :appPackage GROUP BY content_type")
    suspend fun contentTypeBreakdown(appPackage: String): List<ContentTypeCount>

    @Query("SELECT CAST(strftime('%H', timestamp/1000, 'unixepoch') AS INTEGER) as hour, COUNT(*) as count FROM captured_items WHERE (:contentType IS NULL OR content_type = :contentType) AND (:appPackage IS NULL OR app_package = :appPackage) GROUP BY hour ORDER BY hour")
    suspend fun hourlyCounts(contentType: String?, appPackage: String?): List<HourCount>

    @Query("SELECT CAST(strftime('%w', timestamp/1000, 'unixepoch') AS INTEGER) as dow, COUNT(*) as count FROM captured_items WHERE (:contentType IS NULL OR content_type = :contentType) AND (:appPackage IS NULL OR app_package = :appPackage) GROUP BY dow ORDER BY dow")
    suspend fun dayOfWeekCounts(contentType: String?, appPackage: String?): List<DayOfWeekCount>

    @Query("SELECT COUNT(*) FROM captured_items WHERE timestamp BETWEEN :start AND :end AND (:contentType IS NULL OR content_type = :contentType)")
    suspend fun countBetween(start: Long, end: Long, contentType: String?): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE app_package = :appPackage AND timestamp BETWEEN :start AND :end AND (:contentType IS NULL OR content_type = :contentType)")
    suspend fun countBetweenByApp(appPackage: String, start: Long, end: Long, contentType: String?): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE is_bookmarked = 1")
    suspend fun bookmarkedCount(): Int

    @Query("SELECT COUNT(*) FROM captured_items WHERE is_bookmarked = 1 AND timestamp > :since")
    suspend fun bookmarkedCountSince(since: Long): Int

    data class AppCount(
        @ColumnInfo(name = "app_package") val appPackage: String,
        val count: Int,
    )

    data class DateCount(
        val date: String,
        val count: Int,
    )

    data class ContentTypeCount(
        @ColumnInfo(name = "content_type") val contentType: String,
        val count: Int,
    )

    data class HourCount(
        val hour: Int,
        val count: Int,
    )

    data class DayOfWeekCount(
        val dow: Int,
        val count: Int,
    )

    /** Scalar aggregate behind [SearchStatistics]: counts plus the timestamp span. */
    data class StatisticsSummary(
        val total: Int,
        val today: Int,
        val week: Int,
        val yesterday: Int,
        @ColumnInfo(name = "prev_week") val prevWeek: Int,
        @ColumnInfo(name = "first_timestamp") val firstTimestamp: Long?,
        @ColumnInfo(name = "last_timestamp") val lastTimestamp: Long?,
    )
}
