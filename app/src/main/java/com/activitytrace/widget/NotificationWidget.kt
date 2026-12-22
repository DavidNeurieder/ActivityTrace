package com.activitytrace.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.activitytrace.MainActivity
import com.activitytrace.R
import com.activitytrace.model.CapturedItem
import com.activitytrace.store.ActivityTraceDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Database access must not run on the main thread (ANR risk).
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val (items, totalCount) = try {
                val dao = ActivityTraceDatabase.getInstance(context).captureDao()
                dao.getRecentItems(MAX_PREVIEW_ITEMS) to dao.totalCount()
            } catch (_: Exception) {
                emptyList<CapturedItem>() to 0
            }
            try {
                for (appWidgetId in appWidgetIds) {
                    updateAppWidget(context, appWidgetManager, appWidgetId, items, totalCount)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val MAX_PREVIEW_ITEMS = 10

        internal fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            items: List<CapturedItem> = emptyList(),
            totalCount: Int = items.size,
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_layout)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = android.app.PendingIntent.getActivity(
                context, 0, launchIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_container, pendingIntent)

            views.setTextViewText(R.id.widget_count, totalCount.toString())
            val text = when {
                items.isEmpty() -> context.getString(R.string.nothing_captured)
                !WidgetSettings.showPreviews(context) -> context.getString(R.string.widget_previews_hidden)
                else -> items.joinToString("\n") { it.text.take(80) }.take(500)
            }
            views.setTextViewText(R.id.widget_text, text)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
