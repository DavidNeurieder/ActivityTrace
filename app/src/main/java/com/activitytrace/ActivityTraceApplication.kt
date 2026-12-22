package com.activitytrace

import android.app.Application
import com.activitytrace.capture.CaptureIngestor
import com.activitytrace.search.SearchEngine
import com.activitytrace.store.ActivityTraceDatabase
import com.activitytrace.store.ContentHashBackfillWorker
import com.activitytrace.store.RetentionCleanupWorker
import java.io.File

class ActivityTraceApplication : Application() {
    var searchEngine: SearchEngine? = null
        private set
    var captureDao: com.activitytrace.store.CaptureDao? = null
        private set

    override fun onCreate() {
        super.onCreate()
        cleanupStaleExportDirectories()
        try {
            System.loadLibrary("sqlcipher")
            CaptureIngestor.init(this)
            RetentionCleanupWorker.scheduleDaily(this)
            ContentHashBackfillWorker.schedule(this)
            restoreFileIndexingSchedule()
            val db = ActivityTraceDatabase.getInstance(this)
            captureDao = db.captureDao()
            searchEngine = SearchEngine(captureDao!!)
        } catch (_: Throwable) {
            // DB, keystore, or native lib unavailable; search will be unavailable until app restart
        }
    }

    /**
     * Export/restore staging directories can contain plaintext database copies
     * if a previous run was killed. They are only valid while an operation is in
     * flight, so drop them on process start.
     */
    private fun cleanupStaleExportDirectories() {
        listOf("encrypted_export", "encrypted_import", "export_temp", "import_temp").forEach { name ->
            runCatching { File(cacheDir, name).deleteRecursively() }
        }
    }

    private fun restoreFileIndexingSchedule() {
        val prefs = getSharedPreferences("activity_trace", MODE_PRIVATE)
        val schedule = prefs.getString("file_index_schedule", "never") ?: "never"
        when (schedule) {
            "daily" -> com.activitytrace.capture.FileIndexingWorker.scheduleDaily(this)
            "never" -> com.activitytrace.capture.FileIndexingWorker.cancelDaily(this)
        }
    }
}
