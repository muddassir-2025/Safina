package com.muddassir.safina.hadith.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.muddassir.safina.MainActivity
import com.muddassir.safina.R
import com.muddassir.safina.ZikrStore
import com.muddassir.safina.hadith.HadithStore
import com.muddassir.safina.hadith.HadithWorkScheduler

/**
 * Home-screen widget showing the current Hadith reminder. Renders instantly
 * from the persisted reminder and refreshes on the user's schedule.
 */
class HadithReminderWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        HadithWorkScheduler.ensureScheduled(context)
        appWidgetIds.forEach { renderWidget(context, appWidgetManager, it) }
    }

    override fun onEnabled(context: Context) {
        HadithWorkScheduler.ensureScheduled(context)
    }

    companion object {
        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, HadithReminderWidgetProvider::class.java)
            )
            ids.forEach { renderWidget(context, manager, it) }
        }

        private fun renderWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_hadith_reminder)
            val store = HadithStore(context)
            val systemNight = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val dark = ZikrStore(context).darkModeOverride ?: systemNight
            views.setInt(
                R.id.widget_hadith_root,
                "setBackgroundResource",
                if (dark) R.drawable.widget_quran_reminder_bg_dark else R.drawable.widget_quran_reminder_bg
            )
            views.setTextColor(R.id.widget_hadith_label, ContextCompat.getColor(context, R.color.widget_dim))
            views.setTextColor(R.id.widget_hadith_text, ContextCompat.getColor(context, R.color.widget_verse_text))

            val title = store.currentTitle
            val body = store.currentBody
            if (title.isNullOrBlank() && body.isNullOrBlank()) {
                views.setTextViewText(
                    R.id.widget_hadith_text,
                    context.getString(R.string.widget_hadith_loading)
                )
            } else {
                views.setTextViewText(
                    R.id.widget_hadith_text,
                    listOfNotNull(title?.takeIf { it.isNotBlank() }, body?.takeIf { it.isNotBlank() })
                        .joinToString("\n\n")
                )
            }
            views.setOnClickPendingIntent(
                R.id.widget_hadith_root,
                PendingIntent.getActivity(
                    context, 2,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            manager.updateAppWidget(widgetId, views)
        }
    }
}
