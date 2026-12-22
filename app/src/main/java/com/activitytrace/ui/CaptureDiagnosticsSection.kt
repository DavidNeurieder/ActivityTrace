package com.activitytrace.ui

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.activitytrace.R
import com.activitytrace.capture.CaptureDiagnostics
import com.activitytrace.capture.FileIndexingWorker
import com.activitytrace.store.ActivityTraceDatabase
import com.activitytrace.store.ExportErrorLogger
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Read-only health summary: counts, storage use and last-capture timestamps.
 * Never displays captured text, app names or file paths.
 */
@Composable
fun CaptureDiagnosticsSection(context: Context) {
    var totalItems by remember { mutableIntStateOf(0) }
    var bookmarkedItems by remember { mutableIntStateOf(0) }
    var databaseBytes by remember { mutableLongStateOf(0L) }
    var lastNotification by remember { mutableLongStateOf(0L) }
    var lastScreen by remember { mutableLongStateOf(0L) }
    var lastFileIndex by remember { mutableLongStateOf(0L) }
    var errorLogs by remember { mutableIntStateOf(0) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val dao = runCatching {
                ActivityTraceDatabase.getInstance(context).captureDao()
            }.getOrNull()
            totalItems = runCatching { dao?.totalCount() ?: 0 }.getOrDefault(0)
            bookmarkedItems = runCatching { dao?.bookmarkedCount() ?: 0 }.getOrDefault(0)
            databaseBytes = databaseSizeBytes(context)
            lastNotification = CaptureDiagnostics.lastCapture(context, CaptureDiagnostics.Source.NOTIFICATION)
            lastScreen = CaptureDiagnostics.lastCapture(context, CaptureDiagnostics.Source.SCREEN)
            lastFileIndex = context
                .getSharedPreferences("activity_trace", Context.MODE_PRIVATE)
                .getLong(FileIndexingWorker.PREF_LAST_RUN, 0L)
            errorLogs = ExportErrorLogger.getLogFiles(context).size
        }
    }

    Text(
        text = stringResource(R.string.diagnostics_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = stringResource(R.string.diagnostics_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            DiagnosticRow(
                stringResource(R.string.diagnostics_captured_items),
                totalItems.toString(),
            )
            DiagnosticRow(
                stringResource(R.string.diagnostics_bookmarked),
                bookmarkedItems.toString(),
            )
            DiagnosticRow(
                stringResource(R.string.diagnostics_database_size),
                Formatter.formatFileSize(context, databaseBytes),
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            DiagnosticRow(
                stringResource(R.string.diagnostics_last_notification),
                formatTimestamp(lastNotification),
            )
            DiagnosticRow(
                stringResource(R.string.diagnostics_last_screen),
                formatTimestamp(lastScreen),
            )
            DiagnosticRow(
                stringResource(R.string.diagnostics_last_file_index),
                formatTimestamp(lastFileIndex),
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            DiagnosticRow(
                stringResource(R.string.diagnostics_error_logs),
                errorLogs.toString(),
            )
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun formatTimestamp(millis: Long): String {
    if (millis <= 0L) return stringResource(R.string.diagnostics_never)
    return remember(millis) {
        SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(millis))
    }
}

private fun databaseSizeBytes(context: Context): Long {
    val dbFile = context.getDatabasePath(ActivityTraceDatabase.DB_NAME)
    return listOf(dbFile, File("${dbFile.path}-wal"), File("${dbFile.path}-shm"))
        .filter { it.exists() }
        .sumOf { it.length() }
}
