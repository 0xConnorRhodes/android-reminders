package com.connor.reminders

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Phone-side geofences for location reminders. ONE geofence per saved
 *  place (shared by every reminder using that place; Android caps an app
 *  at 100 geofences, and places are few). One trigger per reminder: time
 *  XOR location, never compound.
 *
 *  NO INITIAL TRIGGER: GeofencingRequest initialTrigger = 0, so a
 *  reminder created while Connor is already inside the place (Arrive) or
 *  already outside it (Leave) does NOT fire on registration. It fires on
 *  the next real crossing. The inside/outside state is also seeded from
 *  the last known location at registration time, so the receiver can
 *  record state consistently. */
object GeofenceManager {
    private const val TAG = "RemindersGeofence"

    fun hasLocationPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, GeofenceReceiver::class.java)
        return PendingIntent.getBroadcast(
            ctx, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    /** (Re)register geofences for all cached places that still have a
     *  pending location reminder. Safe to call repeatedly. */
    fun sync(ctx: Context) {
        if (!hasLocationPermission(ctx)) {
            Log.i(TAG, "no fine location permission; geofences not registered")
            return
        }
        val state = LocalStore.cache(ctx)
        val usedPlaceIds = state.reminders
            .filter { it.isPending && it.triggerType == "location" }
            .mapNotNull { it.placeId }.toSet()
        val places = state.places.filter { it.id in usedPlaceIds }
        val client = LocationServices.getGeofencingClient(ctx)
        // Drop everything first so deleted/edited places do not linger.
        client.removeGeofences(pendingIntent(ctx)).addOnCompleteListener {
            if (places.isEmpty()) return@addOnCompleteListener
            val fences = places.map { place ->
                Geofence.Builder()
                    .setRequestId(place.id)
                    .setCircularRegion(place.lat, place.lng, place.radiusM.toFloat())
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                    .build()
            }
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(0) // NO initial trigger: next real crossing only
                .addGeofences(fences)
                .build()
            try {
                client.addGeofences(request, pendingIntent(ctx))
                    .addOnSuccessListener { Log.i(TAG, "registered ${fences.size} geofences") }
                    .addOnFailureListener { Log.w(TAG, "geofence registration failed: $it") }
            } catch (e: SecurityException) {
                Log.w(TAG, "geofence registration needs location permission", e)
            }
            seedInsideState(ctx, places)
        }
    }

    /** Record inside/outside per place from the last known location, so a
     *  reminder created while already there starts from a known state. */
    private fun seedInsideState(ctx: Context, places: List<Place>) {
        if (!hasLocationPermission(ctx)) return
        try {
            LocationServices.getFusedLocationProviderClient(ctx).lastLocation
                .addOnSuccessListener { loc: Location? ->
                    if (loc == null) return@addOnSuccessListener
                    for (place in places) {
                        val out = FloatArray(1)
                        Location.distanceBetween(loc.latitude, loc.longitude, place.lat, place.lng, out)
                        LocalStore.setInside(ctx, place.id, out[0] <= place.radiusM)
                    }
                }
        } catch (e: SecurityException) {
            // permission raced; state seeds on the next sync
        }
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Log.w("RemindersGeofence", "geofence error ${event.errorCode}")
            return
        }
        val transition = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "arrive"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "leave"
            else -> return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val state = LocalStore.cache(context)
                for (fence in event.triggeringGeofences ?: emptyList()) {
                    val placeId = fence.requestId
                    LocalStore.setInside(context, placeId, transition == "arrive")
                    // Location reminders are one-time: firing moves them out
                    // of pending, so Views.firesFor never returns them again.
                    for (reminder in Views.firesFor(state.reminders, placeId, transition)) {
                        SyncEngine.reportFired(context, reminder)
                        val fired = reminder.copy(
                            status = "fired",
                            firedAtMs = System.currentTimeMillis(),
                        )
                        Notifier.post(context, fired)
                    }
                }
                GeofenceManager.sync(context)
            } finally {
                pending.finish()
            }
        }
    }
}

/** After a reboot, geofences and the push registration must be restored
 *  and any queued offline changes flushed. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                PushRegistrar.shipSavedEndpoint(context)
                SyncEngine.flush(context)
                SyncEngine.refresh(context)
                GeofenceManager.sync(context)
            } finally {
                pending.finish()
            }
        }
    }
}
