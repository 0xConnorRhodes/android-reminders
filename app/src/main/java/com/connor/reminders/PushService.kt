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
        LocalStore.saveEndpoint(applicationContext, endpoint.url)
        scope.launch { PushRegistrar.shipSavedEndpoint(applicationContext) }
    }

    override fun onMessage(message: PushMessage, instance: String) {
        val raw = runCatching { String(message.content) }.getOrDefault("")
        val pushed = Reminder.parsePush(raw, System.currentTimeMillis()) ?: run {
            Log.w(TAG, "unexpected push payload")
            return
        }
        // Merge into the cache: the full server copy (with trigger/series
        // info) wins when present; the push marks it fired either way.
        val cached = LocalStore.cache(applicationContext).reminders.firstOrNull { it.id == pushed.id }
        val item = (cached ?: pushed).copy(
            status = "fired",
            firedAtMs = System.currentTimeMillis(),
        )
        SyncEngine.upsertReminder(applicationContext, item)
        // Always show it, however old: no expiry check anywhere.
        Notifier.post(applicationContext, item)
        scope.launch { SyncEngine.refresh(applicationContext) }
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        Log.w(TAG, "registration failed: $reason")
    }

    override fun onUnregistered(instance: String) {
        val deviceId = LocalStore.deviceId(applicationContext)
        val hadEndpoint = LocalStore.endpoint(applicationContext) != null
        LocalStore.clearEndpoint(applicationContext)
        if (hadEndpoint) scope.launch { ApiClient.unregisterPush(deviceId) }
    }

    companion object {
        private const val TAG = "RemindersPush"
    }
}

object PushRegistrar {
    /** Re-ship the saved endpoint (with the phone's current timezone, so
     *  series follow the phone) on every app open until the server
     *  confirms it. The server upserts by deviceId, so retries are
     *  idempotent. */
    fun shipSavedEndpoint(ctx: android.content.Context): Boolean {
        val endpoint = LocalStore.endpoint(ctx) ?: return false
        val ok = ApiClient.registerPush(
            LocalStore.deviceId(ctx), endpoint, LocalStore.currentTimezone(),
        )
        if (ok) {
            LocalStore.markRegistered(ctx)
            LocalStore.markTimezoneReported(ctx, LocalStore.currentTimezone())
        }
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
