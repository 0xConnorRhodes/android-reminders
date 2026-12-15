package com.connor.reminders

import android.content.Context
import org.json.JSONArray
import java.util.TimeZone
import java.util.UUID

/** SharedPreferences persistence: push endpoint + device id (v1 keys kept),
 *  the cached backend state (rendered offline), the offline op queue, the
 *  last reported timezone, per-place inside/outside geofence state, and
 *  the used push message IDs (single-use replay guard). */
object LocalStore {
    private const val PREFS = "reminders"
    private const val KEY_ENDPOINT = "push_endpoint"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_REGISTERED = "endpoint_registered"
    private const val KEY_CACHE = "state_cache_json"
    private const val KEY_QUEUE = "op_queue_json"
    private const val KEY_TZ = "reported_timezone"
    private const val KEY_INSIDE = "place_inside_"
    private const val KEY_USED_MSG = "used_push_message_ids"
    private const val MAX_USED_MSG = 200

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun deviceId(ctx: Context): String {
        val p = prefs(ctx)
        return p.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
            p.edit().putString(KEY_DEVICE, it).apply()
        }
    }

    fun saveEndpoint(ctx: Context, endpoint: String) {
        prefs(ctx).edit().putString(KEY_ENDPOINT, endpoint).putBoolean(KEY_REGISTERED, false).apply()
    }

    fun endpoint(ctx: Context): String? = prefs(ctx).getString(KEY_ENDPOINT, null)
    fun isRegistered(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_REGISTERED, false)
    fun markRegistered(ctx: Context) { prefs(ctx).edit().putBoolean(KEY_REGISTERED, true).apply() }
    fun clearEndpoint(ctx: Context) {
        prefs(ctx).edit().remove(KEY_ENDPOINT).putBoolean(KEY_REGISTERED, false).apply()
    }

    // -- replay guard -----------------------------------------------------------

    fun isUsedMessage(ctx: Context, id: String): Boolean =
        prefs(ctx).getStringSet(KEY_USED_MSG, emptySet())?.contains(id) == true

    fun markMessageUsed(ctx: Context, id: String) {
        val p = prefs(ctx)
        val current = (p.getStringSet(KEY_USED_MSG, emptySet()) ?: emptySet()).toMutableList()
        current.remove(id)
        current.add(id)
        while (current.size > MAX_USED_MSG) current.removeAt(0)
        p.edit().putStringSet(KEY_USED_MSG, current.toSet()).apply()
    }

    // -- cached state ---------------------------------------------------------
    fun cache(ctx: Context): AppState {
        val raw = prefs(ctx).getString(KEY_CACHE, null) ?: return AppState()
        return runCatching { AppState.fromJson(org.json.JSONObject(raw)) }.getOrDefault(AppState())
    }

    fun saveCache(ctx: Context, state: AppState) {
        prefs(ctx).edit().putString(KEY_CACHE, state.toJson().toString()).apply()
    }

    // -- offline queue ----------------------------------------------------------
    fun queue(ctx: Context): List<QueuedOp> {
        val raw = prefs(ctx).getString(KEY_QUEUE, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(QueuedOp::fromJson) }
    }

    fun saveQueue(ctx: Context, ops: List<QueuedOp>) {
        val arr = JSONArray().apply { ops.forEach { put(it.toJson()) } }
        prefs(ctx).edit().putString(KEY_QUEUE, arr.toString()).apply()
    }

    fun enqueue(ctx: Context, op: QueuedOp) {
        saveQueue(ctx, queue(ctx) + op)
    }

    // -- timezone -----------------------------------------------------------------
    fun currentTimezone(): String = TimeZone.getDefault().id

    fun reportedTimezone(ctx: Context): String? = prefs(ctx).getString(KEY_TZ, null)
    fun markTimezoneReported(ctx: Context, tz: String) {
        prefs(ctx).edit().putString(KEY_TZ, tz).apply()
    }

    // -- API configuration ------------------------------------------------------------
    // Entered once in Settings; nothing about the server is baked into
    // the build. Blank means unconfigured, and every request then
    // reports the offline status (ApiClient), so the app runs on cache.
    private const val KEY_API_BASE = "api_base"
    private const val KEY_API_TOKEN = "api_token"

    fun apiBase(ctx: Context): String? =
        prefs(ctx).getString(KEY_API_BASE, null)?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    fun apiToken(ctx: Context): String? =
        prefs(ctx).getString(KEY_API_TOKEN, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun saveApiConfig(ctx: Context, base: String, token: String) {
        prefs(ctx).edit()
            .putString(KEY_API_BASE, base.trim())
            .putString(KEY_API_TOKEN, token.trim())
            .apply()
    }

    fun isConfigured(ctx: Context): Boolean = apiBase(ctx) != null && apiToken(ctx) != null

    // -- geofence inside state ------------------------------------------------------
    fun setInside(ctx: Context, placeId: String, inside: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_INSIDE + placeId, inside).apply()
    }

    fun inside(ctx: Context, placeId: String): Boolean? {
        val p = prefs(ctx)
        return if (p.contains(KEY_INSIDE + placeId)) p.getBoolean(KEY_INSIDE + placeId, false) else null
    }
}
