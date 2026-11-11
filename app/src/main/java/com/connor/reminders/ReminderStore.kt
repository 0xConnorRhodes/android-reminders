package com.connor.reminders

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ReminderItem(val id: String, val title: String, val body: String, val receivedAtMs: Long) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("body", body).put("receivedAtMs", receivedAtMs)

    companion object {
        fun fromJson(o: JSONObject): ReminderItem = ReminderItem(
            id = o.optString("id"),
            title = o.optString("title"),
            body = o.optString("body"),
            receivedAtMs = o.optLong("receivedAtMs"),
        )

        /** Parse a UnifiedPush payload; null when it is not a reminder. */
        fun parsePush(raw: String, nowMs: Long): ReminderItem? {
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            if (json.optString("kind") != "reminder") return null
            val title = json.optString("title")
            val body = json.optString("body")
            if (title.isBlank() && body.isBlank()) return null
            return ReminderItem(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                title = title.ifBlank { body },
                body = body,
                receivedAtMs = nowMs,
            )
        }
    }
}

/** SharedPreferences persistence: push endpoint, device id, received reminders. */
object ReminderStore {
    private const val PREFS = "reminders"
    private const val KEY_ENDPOINT = "push_endpoint"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_ITEMS = "items_json"
    private const val KEY_REGISTERED = "endpoint_registered"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun deviceId(ctx: Context): String {
        val p = prefs(ctx)
        return p.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
            p.edit().putString(KEY_DEVICE, it).apply()
        }
    }

    /** Persist the endpoint the moment it arrives, before any network call
     *  (door incident: onNewEndpoint is one-shot; the saved copy is the only
     *  one the app can retry with). */
    fun saveEndpoint(ctx: Context, endpoint: String) {
        prefs(ctx).edit().putString(KEY_ENDPOINT, endpoint).putBoolean(KEY_REGISTERED, false).apply()
    }

    fun endpoint(ctx: Context): String? = prefs(ctx).getString(KEY_ENDPOINT, null)
    fun isRegistered(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_REGISTERED, false)
    fun markRegistered(ctx: Context) { prefs(ctx).edit().putBoolean(KEY_REGISTERED, true).apply() }
    fun clearEndpoint(ctx: Context) {
        prefs(ctx).edit().remove(KEY_ENDPOINT).putBoolean(KEY_REGISTERED, false).apply()
    }

    fun items(ctx: Context): List<ReminderItem> {
        val raw = prefs(ctx).getString(KEY_ITEMS, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(ReminderItem::fromJson) }
    }

    fun addItem(ctx: Context, item: ReminderItem) {
        val list = (listOf(item) + items(ctx)).take(100)
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        prefs(ctx).edit().putString(KEY_ITEMS, arr.toString()).apply()
    }
}
