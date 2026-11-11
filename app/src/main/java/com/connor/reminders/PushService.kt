package com.connor.reminders

import android.app.Activity
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

/**
 * UnifiedPush wake via the ntfy distributor app (same pattern as the clock
 * app; see apps/android/learnings/unifiedpush-realtime-notifications.md).
 * No foreground service, no persistent notification.
 */
class RemindersPushService : PushService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        // Persist FIRST, before any network call (one-shot callback).
        ReminderStore.saveEndpoint(applicationContext, endpoint.url)
        scope.launch { PushRegistrar.shipSavedEndpoint(applicationContext) }
    }

    override fun onMessage(message: PushMessage, instance: String) {
        val raw = runCatching { String(message.content) }.getOrDefault("")
        val item = ReminderItem.parsePush(raw, System.currentTimeMillis()) ?: run {
            Log.w(TAG, "unexpected push payload")
            return
        }
        ReminderStore.addItem(applicationContext, item)
        Notifier.post(applicationContext, item)
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        Log.w(TAG, "registration failed: $reason")
    }

    override fun onUnregistered(instance: String) {
        val deviceId = ReminderStore.deviceId(applicationContext)
        val hadEndpoint = ReminderStore.endpoint(applicationContext) != null
        ReminderStore.clearEndpoint(applicationContext)
        if (hadEndpoint) scope.launch { RemindersApi.unregisterPush(deviceId) }
    }

    companion object {
        private const val TAG = "RemindersPush"
    }
}

object PushRegistrar {
    /** Re-ship the saved endpoint on every app open until the server confirms
     *  it. The server upserts by deviceId, so retries are idempotent. */
    fun shipSavedEndpoint(ctx: android.content.Context): Boolean {
        val endpoint = ReminderStore.endpoint(ctx) ?: return false
        val ok = RemindersApi.registerPush(ReminderStore.deviceId(ctx), endpoint)
        if (ok) ReminderStore.markRegistered(ctx)
        return ok
    }

    /** Idempotent UnifiedPush registration; safe on every app open. */
    fun register(activity: Activity) {
        if (UnifiedPush.getDistributors(activity).isEmpty()) return
        UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { success ->
            if (success) {
                UnifiedPush.register(activity, messageForDistributor = "Reminders")
            }
        }
    }
}
