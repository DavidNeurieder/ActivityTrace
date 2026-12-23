package com.activitytrace.ui

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.activitytrace.R
import com.activitytrace.model.BlockedApp
import com.activitytrace.store.ActivityTraceDatabase
import com.activitytrace.model.CapturedItem
import com.activitytrace.model.SavedSearch
import com.activitytrace.search.DateRanges
import com.activitytrace.search.QueryParser
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val query by viewModel.query.collectAsState()
    val results by viewModel.results.collectAsState()
    val contentTypeFilter by viewModel.contentTypeFilter.collectAsState()
    val bookmarkedOnly by viewModel.bookmarkedOnly.collectAsState()
    val showStats by viewModel.showStats.collectAsState()
    val appFilter by viewModel.appFilter.collectAsState()
    val dateFilter by viewModel.dateFilter.collectAsState()
    val loadedCount by viewModel.loadedCount.collectAsState()
    val statistics by viewModel.statistics.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()
    val loadingMore by viewModel.loadingMore.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    val searchHistoryEnabled by viewModel.searchHistoryEnabled.collectAsState()
    val savedSearches by viewModel.savedSearches.collectAsState()
    val keywords = remember(query) {
        if (query.isBlank()) {
            emptyList()
        } else {
            QueryParser.parse(query).let { parsed ->
                parsed.keywords + parsed.phrases.flatMap { it.split(Regex("\\s+")) }
            }
        }
    }
    val canOpenPackages by viewModel.canOpenPackages.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var contextMenuTarget by remember { mutableStateOf<CapturedItem?>(null) }
    var showRecentSearchesDialog by remember { mutableStateOf(false) }
    var showSaveSearchDialog by remember { mutableStateOf(false) }
    var showManageSearchesDialog by remember { mutableStateOf(false) }
    var savedSearchName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<SavedSearch?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = { viewModel.setShowStats(!showStats) }) {
                        Icon(
                            imageVector = if (showStats) Icons.AutoMirrored.Filled.List else Icons.Default.BarChart,
                            contentDescription = if (showStats) stringResource(R.string.statistics_show_results)
                                                 else stringResource(R.string.statistics_title),
                            tint = if (showStats) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.search_settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).navigationBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { viewModel.onQueryChange(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        singleLine = true,
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onQueryChange("") }) {
                                    Icon(
                                        Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.clear_search),
                                    )
                                }
                            }
                        },
                    )
                }
            }

            val showRecentSearchesButton = searchHistoryEnabled && recentSearches.isNotEmpty()
            if (query.isNotBlank() || savedSearches.isNotEmpty() || showRecentSearchesButton) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (showRecentSearchesButton) {
                        TextButton(onClick = { showRecentSearchesDialog = true }) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.search_history_title))
                        }
                    }
                    if (query.isNotBlank()) {
                        TextButton(
                            onClick = {
                                savedSearchName = query
                                showSaveSearchDialog = true
                            },
                        ) {
                            Text(stringResource(R.string.saved_search_save))
                        }
                    }
                    savedSearches.forEach { saved ->
                        AssistChip(
                            onClick = { viewModel.applySavedSearch(saved) },
                            label = { Text(saved.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = if (saved.isPinned) {
                                {
                                    Icon(
                                        Icons.Default.Bookmark,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                    if (savedSearches.isNotEmpty()) {
                        TextButton(onClick = { showManageSearchesDialog = true }) {
                            Text(stringResource(R.string.saved_searches_manage))
                        }
                    }
                }
            }

            val distinctApps = remember(results) { viewModel.getDistinctAppPackages() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterDropdown(
                    selected = if (bookmarkedOnly) "bookmarked" else contentTypeFilter,
                    onSelect = { type ->
                        if (type == "bookmarked") {
                            viewModel.setBookmarkedFilter(!bookmarkedOnly)
                        } else {
                            viewModel.setContentTypeFilter(type)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                AppFilterDropdown(
                    context = context,
                    apps = distinctApps,
                    selected = appFilter,
                    onSelect = { viewModel.setAppFilter(it) },
                    modifier = Modifier.weight(1f),
                )
                DateFilterDropdown(
                    selected = dateFilter,
                    onToday = { viewModel.quickDateFilterToday() },
                    onThisWeek = { viewModel.quickDateFilterThisWeek() },
                    onThisMonth = { viewModel.quickDateFilterThisMonth() },
                    onClear = { viewModel.setDateFilter(null) },
                    onPickDay = { showDatePicker = true },
                    modifier = Modifier.weight(1f),
                )
            }

            if (showStats) {
                StatisticsScreen(
                    statistics = statistics,
                    selectedType = contentTypeFilter,
                    selectedApp = appFilter,
                    dateRangeMs = dateFilter,
                    onAppClick = { viewModel.setAppFilter(it) },
                    modifier = Modifier.fillMaxSize().weight(1f),
                )
            } else {
                if (results.isNotEmpty()) {
                    val resultCountText = if (hasMore) {
                        context.resources.getQuantityString(R.plurals.result_count_capped, loadedCount, loadedCount)
                    } else {
                        context.resources.getQuantityString(R.plurals.result_count, loadedCount, loadedCount)
                    }
                    Text(
                        text = resultCountText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                val todayLabel = stringResource(R.string.date_today)
                val yesterdayLabel = stringResource(R.string.date_yesterday)
                val thisWeekLabel = stringResource(R.string.date_this_week)
                val olderLabel = stringResource(R.string.date_older)
                val couldNotOpenMessage = stringResource(R.string.could_not_open)
                val grouped = remember(results, todayLabel, yesterdayLabel, thisWeekLabel, olderLabel) {
                    groupByDate(results, todayLabel, yesterdayLabel, thisWeekLabel, olderLabel)
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (results.isEmpty()) {
                        item {
                            EmptyState(query = query, filter = if (bookmarkedOnly) "bookmarked" else contentTypeFilter)
                        }
                    } else {
                        grouped.forEach { (dateLabel, items) ->
                            item(key = dateLabel) {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items.forEach { captured ->
                                item(key = captured.id) {
                                    val canOpen = captured.metadata != null || canOpenPackages[captured.appPackage] == true
                                    ResultCard(
                                        item = captured,
                                        appName = resolveAppName(context, captured.appPackage, captured.appName),
                                        canOpen = canOpen,
                                        onOpenApp = {
                                            if (!openItem(context, captured.appPackage, captured.metadata, captured.category)) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(couldNotOpenMessage)
                                                }
                                            }
                                        },
                                        onLongClick = { contextMenuTarget = captured },
                                        onToggleBookmark = { viewModel.toggleBookmark(captured) },
                                        keywords = keywords,
                                    )
                                }
                            }
                        }
                        if (hasMore) {
                            item(key = "load-more") {
                                LoadMoreRow(
                                    loading = loadingMore,
                                    onClick = { viewModel.loadMore() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showDatePicker) {
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = dateFilter
                    ?.let { DateRanges.pickerMillisForLocal(it.first) },
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { selected ->
                                viewModel.setDateFilter(
                                    DateRanges.dayRangeForPickerMillis(selected),
                                )
                            }
                            showDatePicker = false
                        },
                    ) {
                        Text(stringResource(R.string.ok))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            ) {
                DatePicker(state = datePickerState)
            }
        }

        if (showRecentSearchesDialog) {
            AlertDialog(
                onDismissRequest = { showRecentSearchesDialog = false },
                title = { Text(stringResource(R.string.search_history_title)) },
                text = {
                    Column {
                        if (recentSearches.isEmpty()) {
                            Text(stringResource(R.string.search_history_empty))
                        }
                        recentSearches.forEach { recent ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showRecentSearchesDialog = false
                                        viewModel.selectRecentSearch(recent)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = recent,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { viewModel.removeRecentSearch(recent) },
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.search_history_remove),
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.clearRecentSearches()
                            showRecentSearchesDialog = false
                        },
                    ) {
                        Text(stringResource(R.string.search_history_clear))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRecentSearchesDialog = false }) {
                        Text(stringResource(R.string.done))
                    }
                },
            )
        }

        if (showSaveSearchDialog) {
            AlertDialog(
                onDismissRequest = { showSaveSearchDialog = false },
                title = { Text(stringResource(R.string.saved_search_save_title)) },
                text = {
                    OutlinedTextField(
                        value = savedSearchName,
                        onValueChange = { savedSearchName = it },
                        label = { Text(stringResource(R.string.saved_search_name_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("saved_search_name"),
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = savedSearchName.isNotBlank(),
                        onClick = {
                            viewModel.saveCurrentSearch(savedSearchName)
                            showSaveSearchDialog = false
                        },
                    ) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSaveSearchDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        if (showManageSearchesDialog) {
            AlertDialog(
                onDismissRequest = { showManageSearchesDialog = false },
                title = { Text(stringResource(R.string.saved_searches_title)) },
                text = {
                    Column {
                        if (savedSearches.isEmpty()) {
                            Text(stringResource(R.string.saved_searches_empty))
                        }
                        savedSearches.forEach { saved ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = saved.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            renameTarget = saved
                                            renameText = saved.name
                                        },
                                )
                                IconButton(onClick = { viewModel.toggleSavedSearchPin(saved) }) {
                                    Icon(
                                        imageVector = if (saved.isPinned) {
                                            Icons.Default.Bookmark
                                        } else {
                                            Icons.Default.BookmarkBorder
                                        },
                                        contentDescription = stringResource(
                                            if (saved.isPinned) R.string.saved_search_unpin else R.string.saved_search_pin,
                                        ),
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteSavedSearch(saved) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.saved_search_delete),
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showManageSearchesDialog = false }) {
                        Text(stringResource(R.string.done))
                    }
                },
            )
        }

        renameTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                title = { Text(stringResource(R.string.saved_search_rename_title)) },
                text = {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text(stringResource(R.string.saved_search_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = renameText.isNotBlank(),
                        onClick = {
                            viewModel.renameSavedSearch(target, renameText)
                            renameTarget = null
                        },
                    ) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { renameTarget = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        if (contextMenuTarget != null) {
            val copiedToClipboardMessage = stringResource(R.string.copied_to_clipboard)
            val target = contextMenuTarget!!
            AlertDialog(
                onDismissRequest = { contextMenuTarget = null },
                title = {
                    Text(resolveAppName(context, target.appPackage, target.appName))
                },
                text = {
                    Column {
                        TextButton(
                            onClick = {
                                copyToClipboard(context, target.text)
                                contextMenuTarget = null
                                scope.launch {
                                    snackbarHostState.showSnackbar(copiedToClipboardMessage)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.copy_to_clipboard))
                        }
                        if (target.appPackage != "local") {
                            TextButton(
                                onClick = {
                                    contextMenuTarget = null
                                    scope.launch {
                                        val db = ActivityTraceDatabase.getInstance(context)
                                        db.blockedAppDao().insert(com.activitytrace.model.BlockedApp(target.appPackage))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.block_this_app))
                            }
                        }
                    }
                },
                confirmButton = {},
            )
        }
    }
}

@Composable
private fun FilterDropdown(
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filters = listOf(
        null to stringResource(R.string.filter_all),
        "notification" to stringResource(R.string.filter_notifications),
        "screen" to stringResource(R.string.filter_accessibility),
        "toast" to stringResource(R.string.filter_toast),
        "page" to stringResource(R.string.filter_folders),
        "bookmarked" to stringResource(R.string.filter_bookmarked),
    )
    val selectedLabel = filters.first { it.first == selected }.second
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            filters.forEach { (type, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = { onSelect(type); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun AppFilterDropdown(
    context: Context,
    apps: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedLabel = if (selected == null) stringResource(R.string.filter_all_apps)
                        else resolveAppName(context, selected)
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_all_apps)) },
                onClick = { onSelect(null); expanded = false },
            )
            apps.forEach { app ->
                val name = resolveAppName(context, app)
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = { onSelect(app); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun DateFilterDropdown(
    selected: Pair<Long, Long>?,
    onToday: () -> Unit,
    onThisWeek: () -> Unit,
    onThisMonth: () -> Unit,
    onClear: () -> Unit,
    onPickDay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedDay = selected?.let { DateRanges.singleDayOf(it) }
    val locale = LocalLocale.current.platformLocale
    val selectedLabel = when {
        selected == null -> stringResource(R.string.filter_all_time)
        isTodayFilter(selected) -> stringResource(R.string.date_today)
        isThisWeekFilter(selected) -> stringResource(R.string.date_this_week)
        isThisMonthFilter(selected) -> stringResource(R.string.date_this_month)
        selectedDay != null -> selectedDay.format(
            java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", locale),
        )
        else -> stringResource(R.string.filter_all_time)
    }
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_all_time)) },
                onClick = { onClear(); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.date_today)) },
                onClick = { onToday(); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.date_this_week)) },
                onClick = { onThisWeek(); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.date_this_month)) },
                onClick = { onThisMonth(); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.date_pick_day)) },
                onClick = { onPickDay(); expanded = false },
            )
        }
    }
}

private fun isTodayFilter(range: Pair<Long, Long>?): Boolean {
    if (range == null) return false
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return range.first == cal.timeInMillis
}

private fun isThisWeekFilter(range: Pair<Long, Long>?): Boolean {
    if (range == null) return false
    val cal = Calendar.getInstance()
    cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return range.first == cal.timeInMillis
}

private fun isThisMonthFilter(range: Pair<Long, Long>?): Boolean {
    if (range == null) return false
    val cal = Calendar.getInstance()
    cal.set(Calendar.DAY_OF_MONTH, 1)
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return range.first == cal.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ResultCard(
    item: CapturedItem,
    appName: String,
    canOpen: Boolean,
    onOpenApp: () -> Unit,
    onLongClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    keywords: List<String>,
) {
    var expanded by remember { mutableStateOf(false) }

Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .semantics(mergeDescendants = true) { }
                .combinedClickable(
                onClick = { expanded = !expanded },
                onLongClick = onLongClick,
            ),
        colors = CardDefaults.cardColors(),
    ) {
        val context = LocalContext.current
        val appIcon = remember(item.appPackage, item.appName, item.demoDatasetId) {
            AppIconResolver.resolve(context, item)
        }

        ListItem(
            leadingContent = {
                if (appIcon != null) {
                    Icon(
                        painter = BitmapPainter(appIcon),
                        contentDescription = item.contentType,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(40.dp).clip(CircleShape),
                    )
                } else {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = contentTypeIcon(item.contentType),
                                contentDescription = item.contentType,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            },
            headlineContent = {
                Column {
                    val scanText = if (expanded) item.text else item.text.take(250)
                    val annotated = remember(scanText, keywords) { highlightText(scanText, keywords) }
                    Text(
                        text = annotated,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (expanded) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.show_less),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            supportingContent = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (item.imageBlob != null) {
                        val bitmap = remember(item.imageBlob) {
                            BitmapFactory.decodeByteArray(item.imageBlob, 0, item.imageBlob.size)
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val supportText = remember(item.timestamp, appName, keywords) {
                            highlightText("$appName • ${formatTimestampShort(item.timestamp)}", keywords)
                        }
                        Text(
                            text = supportText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onToggleBookmark) {
                            Icon(
                                imageVector = if (item.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = stringResource(
                                    if (item.isBookmarked) R.string.remove_bookmark else R.string.add_bookmark
                                ),
                                tint = if (item.isBookmarked) MaterialTheme.colorScheme.primary
                                       else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (canOpen) {
                            IconButton(onClick = onOpenApp) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = stringResource(R.string.open_app),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun LoadMoreRow(
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        OutlinedButton(
            onClick = onClick,
            enabled = !loading,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(stringResource(R.string.load_more))
        }
    }
}

@Composable
private fun EmptyState(query: String, filter: String?) {
    val subtitle = when {
        query.isNotEmpty() -> stringResource(R.string.empty_no_results, query)
        filter == "bookmarked" -> stringResource(R.string.empty_no_bookmarks)
        filter != null -> stringResource(R.string.empty_no_filter, filter)
        else -> stringResource(R.string.nothing_captured)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Default.Notifications,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun groupByDate(
    items: List<CapturedItem>,
    todayLabel: String,
    yesterdayLabel: String,
    thisWeekLabel: String,
    olderLabel: String,
): List<Pair<String, List<CapturedItem>>> {
    val calendar = Calendar.getInstance()
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    val todayStart = calendar.timeInMillis

    calendar.add(Calendar.DAY_OF_YEAR, -1)
    val yesterdayStart = calendar.timeInMillis

    calendar.add(Calendar.DAY_OF_YEAR, -6)
    val weekStart = calendar.timeInMillis

    val todayItems = mutableListOf<CapturedItem>()
    val yesterdayItems = mutableListOf<CapturedItem>()
    val weekItems = mutableListOf<CapturedItem>()
    val olderItems = mutableListOf<CapturedItem>()

    for (item in items) {
        when {
            item.timestamp >= todayStart -> todayItems.add(item)
            item.timestamp >= yesterdayStart -> yesterdayItems.add(item)
            item.timestamp >= weekStart -> weekItems.add(item)
            else -> olderItems.add(item)
        }
    }

    val groups = mutableListOf<Pair<String, List<CapturedItem>>>()
    if (todayItems.isNotEmpty()) groups.add(todayLabel to todayItems)
    if (yesterdayItems.isNotEmpty()) groups.add(yesterdayLabel to yesterdayItems)
    if (weekItems.isNotEmpty()) groups.add(thisWeekLabel to weekItems)
    if (olderItems.isNotEmpty()) groups.add(olderLabel to olderItems)
    return groups
}



private fun contentTypeIcon(type: String): ImageVector = when (type) {
    "notification" -> Icons.Default.Notifications
    "screen" -> Icons.Default.Visibility
    "toast" -> Icons.Default.Warning
    "page" -> Icons.Default.Description
    else -> Icons.Default.Description
}

@Suppress("DEPRECATION")
private fun resolveAppName(context: Context, pkg: String, storedName: String? = null): String {
    if (storedName != null) return storedName
    return try {
        val ai = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            context.packageManager.getApplicationInfo(pkg, 0)
        }
        context.packageManager.getApplicationLabel(ai).toString()
    } catch (_: Exception) {
        pkg
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("activity_trace", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        // Keep Android 13+ from showing a preview of captured content.
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)
}

private fun openItem(context: Context, appPackage: String, metadata: String? = null, mimeType: String? = null): Boolean {
    if (appPackage == "local" && metadata != null) {
        // Metadata comes from the database, which a restored backup can
        // influence: only open a content URI we can actually read, and never
        // hand an arbitrary URI to another app.
        val uri = runCatching { Uri.parse(metadata) }.getOrNull() ?: return false
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val readable = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
        if (!readable) return false
        val safeMimeType = mimeType?.takeIf {
            it.matches(Regex("[A-Za-z0-9.+-]+/[A-Za-z0-9.+-]+"))
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = uri
                type = safeMimeType
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
    val launchIntent = context.packageManager.getLaunchIntentForPackage(appPackage)
    if (launchIntent != null) {
        context.startActivity(launchIntent)
        return true
    }
    val intent = Intent(Intent.ACTION_MAIN).apply {
        setPackage(appPackage)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val ri = context.packageManager.queryIntentActivities(intent, 0)
        .firstOrNull { it.activityInfo.packageName == appPackage }
    if (ri != null) {
        intent.setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
        context.startActivity(intent)
        return true
    }
    return false
}

private fun highlightText(text: String, keywords: List<String>): AnnotatedString {
    if (keywords.isEmpty()) return AnnotatedString(text)
    val lower = text.lowercase()
    val sorted = keywords.sortedByDescending { it.length }
    val lowerKeywords = sorted.map { it.lowercase() }
    val matches = mutableListOf<IntRange>()
    var i = 0
    while (i < lower.length && matches.size < 30) {
        for (k in lowerKeywords.indices) {
            val kw = lowerKeywords[k]
            if (i + kw.length <= lower.length && lower.regionMatches(i, kw, 0, kw.length)) {
                matches.add(i..<i + kw.length)
                i += kw.length - 1
                break
            }
        }
        i++
    }
    return buildAnnotatedString {
        var pos = 0
        for (m in matches) {
            if (m.first < pos) continue
            if (pos < m.first) append(text.substring(pos, m.first))
            withStyle(SpanStyle(background = Color(0x55FFD600))) {
                append(text.substring(m.first, m.last + 1))
            }
            pos = m.last + 1
        }
        if (pos < text.length) append(text.substring(pos))
    }
}

private fun formatTimestampShort(millis: Long): String {
    val zdt = java.time.Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault()).format(zdt)
}
