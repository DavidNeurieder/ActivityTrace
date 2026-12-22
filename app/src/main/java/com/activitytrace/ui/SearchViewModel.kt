package com.activitytrace.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.activitytrace.model.CapturedItem
import com.activitytrace.model.SavedSearch
import com.activitytrace.search.SearchCriteria
import com.activitytrace.search.SearchEngineApi
import com.activitytrace.search.SearchHistory
import com.activitytrace.search.SearchPage
import com.activitytrace.search.SearchStatistics
import com.activitytrace.search.StatisticsWindow
import com.activitytrace.search.dailyBucketCount
import com.activitytrace.store.ActivityTraceDatabase
import com.activitytrace.store.CaptureDao
import com.activitytrace.store.SavedSearchDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchViewModel(
    private val searchEngine: SearchEngineApi,
    application: Application,
    private val debounceMillis: Long = DEBOUNCE_MILLIS_DEFAULT,
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("activity_trace", Context.MODE_PRIVATE)

    private val _query = MutableStateFlow(prefs.getString("search_query", "") ?: "")
    val query = _query.asStateFlow()
    private val _queryToPersist = MutableStateFlow<String?>(null)

    private val _recentSearches = MutableStateFlow(
        SearchHistory.read(prefs.getString(SearchHistory.PREF_KEY, null)),
    )
    val recentSearches = _recentSearches.asStateFlow()

    private val _searchHistoryEnabled = MutableStateFlow(
        prefs.getBoolean(SearchHistory.PREF_ENABLED, true),
    )
    val searchHistoryEnabled = _searchHistoryEnabled.asStateFlow()

    private val _results = MutableStateFlow<List<CapturedItem>>(emptyList())
    val results = _results.asStateFlow()

    private val _loadedCount = MutableStateFlow(0)
    val loadedCount = _loadedCount.asStateFlow()

    private val _hasMore = MutableStateFlow(false)
    val hasMore = _hasMore.asStateFlow()

    private val _loadingMore = MutableStateFlow(false)
    val loadingMore = _loadingMore.asStateFlow()

    private val _offset = MutableStateFlow(0)

    private val _contentTypeFilter = MutableStateFlow<String?>(prefs.getString("content_type_filter", null))
    val contentTypeFilter = _contentTypeFilter.asStateFlow()

    private val _bookmarkedOnly = MutableStateFlow(prefs.getBoolean("bookmarked_filter", false))
    val bookmarkedOnly = _bookmarkedOnly.asStateFlow()

    private val _showStats = MutableStateFlow(prefs.getBoolean("show_stats", false))
    val showStats = _showStats.asStateFlow()

    private val _statistics = MutableStateFlow(SearchStatistics.EMPTY)
    val statistics = _statistics.asStateFlow()

    private val _appFilter = MutableStateFlow<String?>(null)
    val appFilter = _appFilter.asStateFlow()

    private val _dateFilter = MutableStateFlow<Pair<Long, Long>?>(null)
    val dateFilter = _dateFilter.asStateFlow()

    private val _canOpenPackages = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val canOpenPackages = _canOpenPackages.asStateFlow()

    private val _savedSearches = MutableStateFlow<List<SavedSearch>>(emptyList())
    val savedSearches = _savedSearches.asStateFlow()

    private fun getCaptureDao(): CaptureDao? {
        return try {
            ActivityTraceDatabase.getInstance(getApplication()).captureDao()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get captureDao", e)
            null
        }
    }

    private fun getSavedSearchDao(): SavedSearchDao? {
        return try {
            ActivityTraceDatabase.getInstance(getApplication()).savedSearchDao()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get savedSearchDao", e)
            null
        }
    }

    init {
        viewModelScope.launch {
            getSavedSearchDao()?.savedSearchesFlow()
                ?.catch { e ->
                    Log.e(TAG, "Saved searches flow failed", e)
                    emit(emptyList())
                }
                ?.collect { _savedSearches.value = it }
        }

        viewModelScope.launch {
            val persisted = if (debounceMillis > 0) _queryToPersist.debounce(500) else _queryToPersist
            persisted.collect { text ->
                if (text != null) {
                    prefs.edit().putString("search_query", text).apply()
                    recordRecentSearch(text)
                }
            }
        }

        val baseInputs = combine(
            _query, _contentTypeFilter, _bookmarkedOnly,
            _appFilter, _dateFilter,
        ) { q, type, bookmarked, app, date ->
            FilterState(q, type, bookmarked, app, date, 0)
        }
        // One search definition, two execution paths: the paged result query and
        // the SQL statistics aggregates both start from this criteria.
        val criteriaFlow = baseInputs
            .map { it.toCriteria() }
            .distinctUntilChanged()

        val searchInputs = combine(baseInputs, _offset) { state, offset ->
            state.copy(offset = offset)
        }
        val debouncedInputs = if (debounceMillis > 0) {
            searchInputs.debounce(debounceMillis)
        } else {
            searchInputs
        }

        viewModelScope.launch {
            debouncedInputs
                .flatMapLatest { state ->
                    if (state.bookmarked) {
                        val dao = getCaptureDao()
                        if (dao != null) dao.bookmarkedItems().map { SearchPage(it, true) }
                        else flowOf(SearchPage(emptyList(), true))
                    } else {
                        searchEngine.results(
                            criteria = state.toCriteria(),
                            pageSize = PAGE_SIZE,
                            offset = state.offset,
                        )
                    }
                }
                .catch { e ->
                    Log.e(TAG, "Search failed", e)
                    emit(SearchPage(emptyList(), true))
                }
                .collect { page ->
                    if (page.items.isEmpty() && _offset.value > 0) {
                        _hasMore.value = false
                    } else if (page.items.isEmpty()) {
                        _results.value = emptyList()
                        _loadedCount.value = 0
                        _hasMore.value = false
                    } else if (_offset.value == 0) {
                        _results.value = page.items
                        _loadedCount.value = page.items.size
                    } else {
                        _results.value = _results.value + page.items
                        _loadedCount.value = _loadedCount.value + page.items.size
                    }
                    _hasMore.value = !page.isLastPage && page.items.isNotEmpty()
                    _loadingMore.value = false
                }
        }

        // Statistics are only computed while the stats view is visible. They are
        // keyed on the same criteria as the results — never on the loaded page,
        // so scrolling (`_offset`) does not recompute them.
        viewModelScope.launch {
            combine(criteriaFlow, _showStats) { criteria, show -> criteria to show }
                .flatMapLatest { (criteria, show) ->
                    if (!show) {
                        flowOf(SearchStatistics.EMPTY)
                    } else {
                        searchEngine
                            .statistics(
                                criteria = criteria,
                                window = StatisticsWindow.now(),
                                dailyLimit = criteria.dailyBucketCount(),
                            )
                            .catch { e ->
                                Log.e(TAG, "Statistics failed", e)
                                emit(SearchStatistics.EMPTY)
                            }
                    }
                }
                .collect { _statistics.value = it }
        }

        viewModelScope.launch {
            results.collect { items ->
                val packages = items.map { it.appPackage }.distinct()
                val map = packages.associateWith { pkg ->
                    resolveCanOpen(pkg)
                }
                _canOpenPackages.value = map
            }
        }
    }

    private fun resolveCanOpen(appPackage: String): Boolean {
        if (appPackage == "local") return true
        return try {
            val pm = getApplication<Application>().packageManager
            val intent = pm.getLaunchIntentForPackage(appPackage)
            if (intent != null) return true
            val resolveIntent = Intent(Intent.ACTION_MAIN).apply { setPackage(appPackage) }
            pm.queryIntentActivities(resolveIntent, 0)
                .any { it.activityInfo.packageName == appPackage }
        } catch (_: Exception) {
            false
        }
    }

    fun onQueryChange(text: String) {
        resetOffsetForNewSearch()
        _query.value = text
        _queryToPersist.value = text
    }

    private fun recordRecentSearch(text: String) {
        if (!_searchHistoryEnabled.value) return
        val normalized = text.trim()
        if (normalized.isEmpty()) return
        val updated = SearchHistory.record(_recentSearches.value, normalized)
        if (updated == _recentSearches.value) return
        _recentSearches.value = updated
        prefs.edit().putString(SearchHistory.PREF_KEY, SearchHistory.write(updated)).apply()
    }

    fun selectRecentSearch(query: String) {
        onQueryChange(query)
    }

    fun applySavedSearch(search: SavedSearch) {
        onQueryChange(search.query)
    }

    fun saveCurrentSearch(name: String) {
        val query = _query.value.trim().take(SavedSearch.MAX_QUERY_LENGTH)
        val trimmedName = name.trim().take(SavedSearch.MAX_NAME_LENGTH)
        if (query.isEmpty() || trimmedName.isEmpty()) return
        viewModelScope.launch {
            try {
                val dao = getSavedSearchDao() ?: return@launch
                dao.insert(
                    SavedSearch(
                        name = trimmedName,
                        query = query,
                        createdAt = System.currentTimeMillis(),
                        position = dao.nextPosition(),
                    ),
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save search", e)
            }
        }
    }

    fun deleteSavedSearch(search: SavedSearch) {
        viewModelScope.launch {
            try {
                getSavedSearchDao()?.delete(search)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete saved search", e)
            }
        }
    }

    fun toggleSavedSearchPin(search: SavedSearch) {
        viewModelScope.launch {
            try {
                getSavedSearchDao()?.update(search.copy(isPinned = !search.isPinned))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to pin saved search", e)
            }
        }
    }

    fun renameSavedSearch(search: SavedSearch, name: String) {
        val trimmed = name.trim().take(SavedSearch.MAX_NAME_LENGTH)
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            try {
                getSavedSearchDao()?.update(search.copy(name = trimmed))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to rename saved search", e)
            }
        }
    }

    fun removeRecentSearch(query: String) {
        val updated = SearchHistory.remove(_recentSearches.value, query)
        _recentSearches.value = updated
        prefs.edit().putString(SearchHistory.PREF_KEY, SearchHistory.write(updated)).apply()
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        prefs.edit().remove(SearchHistory.PREF_KEY).apply()
    }

    fun setSearchHistoryEnabled(enabled: Boolean) {
        _searchHistoryEnabled.value = enabled
        prefs.edit().putBoolean(SearchHistory.PREF_ENABLED, enabled).apply()
        if (!enabled) {
            clearRecentSearches()
        }
    }

    fun setContentTypeFilter(type: String?) {
        resetOffsetForNewSearch()
        _contentTypeFilter.value = type
        if (type != "bookmarked") {
            _bookmarkedOnly.value = false
            prefs.edit().putBoolean("bookmarked_filter", false).apply()
        }
        prefs.edit().putString("content_type_filter", type).apply()
    }

    fun setBookmarkedFilter(enabled: Boolean) {
        resetOffsetForNewSearch()
        _bookmarkedOnly.value = enabled
        _contentTypeFilter.value = null
        prefs.edit().putBoolean("bookmarked_filter", enabled).apply()
        prefs.edit().putString("content_type_filter", null).apply()
    }

    fun setShowStats(enabled: Boolean) {
        _showStats.value = enabled
        prefs.edit().putBoolean("show_stats", enabled).apply()
    }

    fun toggleBookmark(item: CapturedItem) {
        viewModelScope.launch {
            try {
                getCaptureDao()?.setBookmarked(item.id, !item.isBookmarked)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to toggle bookmark", e)
            }
        }
    }

    fun setAppFilter(appPackage: String?) {
        resetOffsetForNewSearch()
        _appFilter.value = appPackage
    }

    fun setDateFilter(dateRange: Pair<Long, Long>?) {
        resetOffsetForNewSearch()
        _dateFilter.value = dateRange
    }

    fun loadMore() {
        if (_hasMore.value && !_loadingMore.value) {
            _loadingMore.value = true
            _offset.value += PAGE_SIZE
        }
    }

    private fun resetOffsetForNewSearch() {
        if (_offset.value != 0) {
            _offset.value = 0
        }
    }

    fun quickDateFilterToday() {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        setDateFilter(start to cal.timeInMillis)
    }

    fun quickDateFilterThisWeek() {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.WEEK_OF_YEAR, 1)
        setDateFilter(start to cal.timeInMillis)
    }

    fun quickDateFilterThisMonth() {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        setDateFilter(start to cal.timeInMillis)
    }

    fun getDistinctAppPackages(): List<String> {
        return _results.value.map { it.appPackage }.distinct().sorted()
    }

    class Factory(
        private val searchEngine: SearchEngineApi,
        private val application: Application,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SearchViewModel(searchEngine, application) as T
        }
    }

    private data class FilterState(
        val query: String,
        val contentType: String?,
        val bookmarked: Boolean,
        val appPackage: String?,
        val dateRange: Pair<Long, Long>?,
        val offset: Int,
    ) {
        fun toCriteria() = SearchCriteria(
            rawQuery = query,
            contentType = contentType,
            appPackage = appPackage,
            dateRange = dateRange,
            bookmarkedOnly = bookmarked,
        )
    }

    companion object {
        private const val TAG = "SearchViewModel"
        private const val PAGE_SIZE = 50
        private const val DEBOUNCE_MILLIS_DEFAULT = 300L
    }
}
