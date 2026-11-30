package com.connor.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifier {
    const val CHANNEL_ID = "reminders"
    const val ACTION_DONE = "com.connor.reminders.ACTION_DONE"
    const val ACTION_SNOOZE20 = "com.connor.reminders.ACTION_SNOOZE20"
    const val EXTRA_ID = "reminder_id"

    fun ensureChannel(ctx: Context) {
        val manager = ctx.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminder notifications"
                    // Vibrate by default: without this a fresh install posts a
                    // silent notification and Wear OS never buzzes the watch.
                    // Only read at channel creation — existing installs keep
                    // whatever the user set in system settings.
                    enableVibration(true)
                    setVibrationPattern(longArrayOf(0, 300, 200, 300))
                }
            )
        }
    }

    private fun actionIntent(ctx: Context, action: String, id: String, requestCode: Int): PendingIntent {
        val intent = Intent(ctx, ActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_ID, id)
        }
        return PendingIntent.getBroadcast(
            ctx, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** High-importance, heads-up notification with exactly two actions:
     *  Done and Snooze 20 minutes. NO delete intent: swiping the
     *  notification away changes no state (the reminder stays active in
     *  the app until Done/Snooze is chosen). No age check either: a late
     *  reminder always shows.
     *  Rich text: the notification shows ONLY the title (the concise
     *  tagline). The note body, plain or markdown, never goes in the
     *  notification; tapping opens the detail view, which renders it. */
    fun post(ctx: Context, reminder: Reminder) {
        ensureChannel(ctx)
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ID, reminder.id)
        }
        val pending = PendingIntent.getActivity(
            ctx, reminder.id.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val base = reminder.id.hashCode()
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(reminder.title)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .addAction(0, "Done", actionIntent(ctx, ACTION_DONE, reminder.id, base + 1))
            .addAction(0, "Snooze 20m", actionIntent(ctx, ACTION_SNOOZE20, reminder.id, base + 2))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(reminder.id.hashCode(), notification)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS not granted; the reminder is still in-app.
        }
    }

    fun cancel(ctx: Context, reminderId: String) {
        NotificationManagerCompat.from(ctx).cancel(reminderId.hashCode())
    }
}
