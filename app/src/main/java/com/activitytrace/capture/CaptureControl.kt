package com.activitytrace.capture

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService

/**
 * User-controlled pause for all capture sources. This is a privacy/control
 * switch: when paused, notification, accessibility and file-indexing captures
 * are skipped, while existing data and retention remain untouched.
 */
object CaptureControl {
    const val PREFS_NAME = "activity_trace"
    const val PREF_CAPTURE_PAUSED = "capture_paused"

    fun isPaused(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_CAPTURE_PAUSED, false)

    fun setPaused(context: Context, paused: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_CAPTURE_PAUSED, paused)
            .apply()
        try {
            // Keep an installed Quick Settings tile in sync immediately.
            TileService.requestListeningState(
                context,
                ComponentName(context, CaptureTileService::class.java),
            )
        } catch (_: Exception) {
            // No tile installed / service unavailable: nothing to update.
        }
    }
}
