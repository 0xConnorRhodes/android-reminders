package com.connor.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Notification action buttons: Done and Snooze 20 minutes. Both run the
 *  same SyncEngine path as the in-app buttons, so an action taken offline
 *  queues and syncs on reconnect like any other edit. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(Notifier.EXTRA_ID) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminder = LocalStore.cache(context).reminders.firstOrNull { it.id == id }
                    ?: Reminder(id, "", "", "fired", "time")
                when (intent.action) {
                    Notifier.ACTION_DONE -> SyncEngine.done(context, reminder)
                    Notifier.ACTION_SNOOZE20 -> SyncEngine.snooze(context, reminder, 20)
                }
                Notifier.cancel(context, id)
            } finally {
                pending.finish()
            }
        }
    }
}
