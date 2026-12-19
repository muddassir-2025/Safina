package com.muddassir.safina.hadith

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.muddassir.safina.ContentRepository
import com.muddassir.safina.MainActivity
import com.muddassir.safina.R
import com.muddassir.safina.hadith.widget.HadithReminderWidgetProvider
import com.muddassir.safina.markdownToPlainText
import java.util.concurrent.TimeUnit

/**
 * Background worker that refreshes the Hadith reminder with a random published
 * Hadith document from the backend (`/content/random?collection=hadith`).
 * Fully offline-safe: on network failure the cached reminder is kept.
 */
class HadithReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val store = HadithStore(applicationContext)
        if (!store.enabled) return Result.success()
        val repo = ContentRepository(applicationContext)
        return try {
            val doc = repo.randomContent("hadith")
            if (doc != null) {
                val body = markdownToPlainText(doc.content).trim().ifBlank { doc.excerpt }.take(600)
                store.saveCurrent(doc.id, doc.title, body)
                val mode = inputData.getInt(KEY_MODE, MODE_REFRESH)
                if (mode == MODE_REFRESH) {
                    HadithNotifier.notifyReminder(applicationContext, doc.title, body)
                }
            }
            HadithReminderWidgetProvider.refreshAllWidgets(applicationContext)
            Result.success()
        } catch (_: Exception) {
            // Offline or backend unavailable: keep the previous cached reminder.
            HadithReminderWidgetProvider.refreshAllWidgets(applicationContext)
            Result.success()
        }
    }

    companion object {
        const val KEY_MODE = "hadith_worker_mode"
        const val MODE_SILENT = 0
        const val MODE_REFRESH = 1
    }
}

object HadithWorkScheduler {
    private const val PERIODIC_WORK = "hadith_reminder_periodic_refresh"
    private const val REFRESH_NOW_WORK = "hadith_reminder_refresh_now"
    private const val INITIAL_WORK = "hadith_reminder_initial"

    fun ensureScheduled(context: Context) {
        val store = HadithStore(context)
        val wm = WorkManager.getInstance(context)
        if (!store.enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicRequest(context)
        )
        // Fetch an initial reminder quietly so the widget has content promptly.
        wm.enqueueUniqueWork(
            INITIAL_WORK,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<HadithReminderWorker>()
                .setInputData(workDataOf(HadithReminderWorker.KEY_MODE to HadithReminderWorker.MODE_SILENT))
                .build()
        )
    }

    fun reschedule(context: Context) {
        val store = HadithStore(context)
        val wm = WorkManager.getInstance(context)
        if (!store.enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest(context)
        )
        wm.enqueueUniqueWork(
            REFRESH_NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<HadithReminderWorker>()
                .setInputData(workDataOf(HadithReminderWorker.KEY_MODE to HadithReminderWorker.MODE_REFRESH))
                .build()
        )
    }

    fun refreshNow(context: Context) {
        if (!HadithStore(context).enabled) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            REFRESH_NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<HadithReminderWorker>()
                .setInputData(workDataOf(HadithReminderWorker.KEY_MODE to HadithReminderWorker.MODE_REFRESH))
                .build()
        )
    }

    private fun periodicRequest(context: Context): PeriodicWorkRequest {
        val interval = HadithStore(context).intervalHours.toLong()
        return PeriodicWorkRequestBuilder<HadithReminderWorker>(
            interval, TimeUnit.HOURS
        ).setInputData(
            workDataOf(HadithReminderWorker.KEY_MODE to HadithReminderWorker.MODE_REFRESH)
        ).build()
    }
}

object HadithNotifier {
    const val CHANNEL_ID = "hadith_reminders"
    private const val NOTIFICATION_ID = 0x51A8

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.hadith_notification_channel),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.hadith_notification_channel_desc)
                }
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyReminder(context: Context, title: String, body: String) {
        if (!HadithStore(context).enabled) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (body.length > 200) body.take(199).trimEnd() + "…" else body
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_safina)
            .setContentTitle(title.ifBlank { context.getString(R.string.widget_hadith_reminder_title) })
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}
