package com.activitytrace.capture

import android.content.Context

/**
 * Timestamps of the last successful capture per source. Only timestamps are
 * stored, never captured content, so the diagnostics view can be shown without
 * exposing anything the user recorded.
 */
object CaptureDiagnostics {

    const val PREF_LAST_NOTIFICATION = "last_capture_notification"
    const val PREF_LAST_SCREEN = "last_capture_screen"
    const val PREF_LAST_FILE_INDEX = "last_capture_file_index"

    enum class Source {
        NOTIFICATION,
        SCREEN,
        FILE_INDEX,
    }

    fun record(context: Context, source: Source, at: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(CaptureControl.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(prefKey(source), at)
            .apply()
    }

    fun lastCapture(context: Context, source: Source): Long =
        context.getSharedPreferences(CaptureControl.PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(prefKey(source), 0L)

    /** Maps a stored content type to the capture kind it represents. */
    fun sourceForContentType(contentType: String): Source? = when (contentType) {
        "notification" -> Source.NOTIFICATION
        "screen", "toast" -> Source.SCREEN
        "page" -> Source.FILE_INDEX
        else -> null
    }

    private fun prefKey(source: Source): String = when (source) {
        Source.NOTIFICATION -> PREF_LAST_NOTIFICATION
        Source.SCREEN -> PREF_LAST_SCREEN
        Source.FILE_INDEX -> PREF_LAST_FILE_INDEX
    }
}
