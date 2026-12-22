package com.activitytrace.widget

import android.content.Context

/**
 * User-controlled privacy for the home-screen widget. Captured text is only
 * shown when the user explicitly opts in; the default is count-only.
 */
object WidgetSettings {
    private const val PREFS_NAME = "activity_trace"
    const val PREF_SHOW_PREVIEWS = "widget_show_previews"

    fun showPreviews(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_SHOW_PREVIEWS, false)

    fun setShowPreviews(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_SHOW_PREVIEWS, enabled)
            .apply()
    }
}
