package com.connor.reminders

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** v2 model mirroring the /reminders API views. The backend is the source
 *  of truth; these are the cached copies the app renders offline. */

data class Reminder(
    val id: String,
    val title: String,
    val body: String,
    val status: String, // pending | fired | done
    val triggerType: String, // time | location
    val fireAtMs: Long? = null,
    val placeId: String? = null,
    val direction: String? = null, // arrive | leave
    val seriesId: String? = null,
    val occurrenceKeyMs: Long? = null,
    val firedAtMs: Long? = null,
    val doneAtMs: Long? = null,
    val updatedAtMs: Long = 0,
) {
    val isActive: Boolean get() = status == "fired"
    val isPending: Boolean get() = status == "pending"
    val isDone: Boolean get() = status == "done"

    fun toJson(): JSONObject {
        val trig = JSONObject()
            .put("type", triggerType)
        if (triggerType == "time") trig.put("fire_at_ms", fireAtMs ?: 0)
        if (triggerType == "location") {
            trig.put("place_id", placeId ?: "")
            trig.put("direction", direction ?: "arrive")
        }
        return JSONObject()
            .put("id", id).put("title", title).put("body", body).put("status", status)
            .put("trigger", trig)
            .put("fire_at_ms", fireAtMs ?: JSONObject.NULL)
            .put("series_id", seriesId ?: JSONObject.NULL)
            .put("occurrence_key_ms", occurrenceKeyMs ?: JSONObject.NULL)
            .put("fired_at_ms", firedAtMs ?: JSONObject.NULL)
            .put("done_at_ms", doneAtMs ?: JSONObject.NULL)
            .put("updated_at_ms", updatedAtMs)
    }

    companion object {
        fun fromJson(o: JSONObject): Reminder {
            val trig = o.optJSONObject("trigger") ?: JSONObject()
            val type = trig.optString("type", "time")
            return Reminder(
                id = o.optString("id"),
                title = o.optString("title"),
                body = o.optString("body"),
                status = o.optString("status", "pending"),
                triggerType = type,
                fireAtMs = when {
                    type == "time" && trig.has("fire_at_ms") -> trig.optLong("fire_at_ms")
                    o.has("fire_at_ms") && !o.isNull("fire_at_ms") -> o.optLong("fire_at_ms")
                    else -> null
                },
                placeId = if (type == "location") trig.optString("place_id") else null,
                direction = if (type == "location") trig.optString("direction", "arrive") else null,
                seriesId = if (o.isNull("series_id")) null else o.optString("series_id").ifBlank { null },
                occurrenceKeyMs = if (o.isNull("occurrence_key_ms")) null else o.optLong("occurrence_key_ms"),
                firedAtMs = if (o.isNull("fired_at_ms")) null else o.optLong("fired_at_ms"),
                doneAtMs = if (o.isNull("done_at_ms")) null else o.optLong("done_at_ms"),
                updatedAtMs = o.optLong("updated_at_ms"),
            )
        }

        /** Parse a UnifiedPush payload; null when it is not a reminder. */
        fun parsePush(raw: String, nowMs: Long): Reminder? {
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            if (json.optString("kind") != "reminder") return null
            val title = json.optString("title")
            val body = json.optString("body")
            if (title.isBlank() && body.isBlank()) return null
            return Reminder(
                id = json.optString("id").ifBlank { "push-$nowMs" },
                title = title.ifBlank { body },
                body = body,
                status = "fired",
                triggerType = "time",
                firedAtMs = nowMs,
                updatedAtMs = nowMs,
            )
        }
    }
}

data class Series(
    val id: String,
    val title: String,
    val body: String,
    val rule: JSONObject,
    val paused: Boolean,
    val nextFireAtMs: Long? = null,
    val nextOccurrenceId: String? = null,
    val ruleSummary: String = "",
    val updatedAtMs: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("body", body).put("rule", rule)
        .put("paused", paused)
        .put("next_fire_at_ms", nextFireAtMs ?: JSONObject.NULL)
        .put("next_occurrence_id", nextOccurrenceId ?: JSONObject.NULL)
        .put("rule_summary", ruleSummary).put("updated_at_ms", updatedAtMs)

    companion object {
        fun fromJson(o: JSONObject): Series = Series(
            id = o.optString("id"),
            title = o.optString("title"),
            body = o.optString("body"),
            rule = o.optJSONObject("rule") ?: JSONObject(),
            paused = o.optBoolean("paused"),
            nextFireAtMs = if (o.isNull("next_fire_at_ms")) null else o.optLong("next_fire_at_ms"),
            nextOccurrenceId = if (o.isNull("next_occurrence_id")) null else o.optString("next_occurrence_id").ifBlank { null },
            ruleSummary = o.optString("rule_summary"),
            updatedAtMs = o.optLong("updated_at_ms"),
        )
    }
}

data class Place(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val radiusM: Int = 200,
    val address: String = "",
    val updatedAtMs: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("lat", lat).put("lng", lng)
        .put("radius_m", radiusM).put("address", address).put("updated_at_ms", updatedAtMs)

    companion object {
        fun fromJson(o: JSONObject): Place = Place(
            id = o.optString("id"),
            name = o.optString("name"),
            lat = o.optDouble("lat"),
            lng = o.optDouble("lng"),
            radiusM = o.optInt("radius_m", 200),
            address = o.optString("address"),
            updatedAtMs = o.optLong("updated_at_ms"),
        )
    }
}

data class AppState(
    val reminders: List<Reminder> = emptyList(),
    val series: List<Series> = emptyList(),
    val places: List<Place> = emptyList(),
    val endpoints: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("reminders", JSONArray().apply { reminders.forEach { put(it.toJson()) } })
        .put("series", JSONArray().apply { series.forEach { put(it.toJson()) } })
        .put("places", JSONArray().apply { places.forEach { put(it.toJson()) } })
        .put("endpoints", endpoints)

    companion object {
        fun fromJson(o: JSONObject): AppState {
            fun <T> arr(key: String, f: (JSONObject) -> T): List<T> {
                val a = o.optJSONArray(key) ?: return emptyList()
                return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(f) }
            }
            return AppState(
                reminders = arr("reminders", Reminder::fromJson),
                series = arr("series", Series::fromJson),
                places = arr("places", Place::fromJson),
                endpoints = o.optInt("endpoints"),
            )
        }
    }
}

/** A queued offline change: one raw API request plus when the edit was MADE.
 *  Most recent edit wins on the backend, judged by editedAtMs. For creates,
 *  tempId is the local placeholder id replaced by the server id at flush. */
data class QueuedOp(
    val method: String,
    val path: String,
    val body: JSONObject?,
    val editedAtMs: Long,
    val tempId: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("method", method).put("path", path)
        .put("body", body?.toString() ?: JSONObject.NULL)
        .put("edited_at_ms", editedAtMs)
        .put("temp_id", tempId ?: JSONObject.NULL)

    /** Return a copy with every occurrence of [from] swapped for [to]
     *  (temp id -> server id rewrite for ops queued behind a create). */
    fun rewrite(from: String, to: String): QueuedOp = QueuedOp(
        method = method,
        path = path.replace(from, to),
        body = body?.let { JSONObject(it.toString().replace(from, to)) },
        editedAtMs = editedAtMs,
        tempId = if (tempId == from) null else tempId,
    )

    companion object {
        fun fromJson(o: JSONObject): QueuedOp = QueuedOp(
            method = o.optString("method"),
            path = o.optString("path"),
            body = if (o.isNull("body")) null else runCatching { JSONObject(o.optString("body")) }.getOrNull(),
            editedAtMs = o.optLong("edited_at_ms"),
            tempId = if (o.isNull("temp_id")) null else o.optString("temp_id").ifBlank { null },
        )

        fun rewriteAll(ops: List<QueuedOp>, from: String, to: String): List<QueuedOp> =
            ops.map { it.rewrite(from, to) }
    }
}

/** Pure view logic, shared by the UI and unit tests. */
object Views {
    const val PAST_DAYS = 30

    fun upcoming(state: AppState): List<Reminder> =
        state.reminders.filter { it.isPending || it.isActive }
            .sortedWith(compareBy({ if (it.isActive) 0 else 1 }, { it.fireAtMs ?: Long.MAX_VALUE }))

    /** Past shows Done only, last 30 days (the store keeps everything). */
    fun past(state: AppState, nowMs: Long): List<Reminder> {
        val cutoff = nowMs - PAST_DAYS * 86_400_000L
        return state.reminders.filter { it.isDone && (it.doneAtMs ?: 0) >= cutoff }
            .sortedByDescending { it.doneAtMs ?: 0 }
    }

    sealed class Group(val label: String) {
        class Active(items: List<Reminder>) : Group("Needs attention")
        class Simple(label: String, val items: List<Reminder>) : Group(label)
    }

    /** Upcoming grouped Overdue/Today/Tomorrow/Later (+ location section). */
    fun upcomingGroups(state: AppState, nowMs: Long): List<Pair<String, List<Reminder>>> {
        val rows = upcoming(state)
        val groups = mutableListOf<Pair<String, List<Reminder>>>()
        val active = rows.filter { it.isActive }
        if (active.isNotEmpty()) groups += "Overdue" to active
        val time = rows.filter { !it.isActive && it.triggerType == "time" }
        fun dayStart(offset: Int): Long {
            val c = Calendar.getInstance()
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            c.add(Calendar.DAY_OF_YEAR, offset)
            return c.timeInMillis
        }
        val today = time.filter { (it.fireAtMs ?: 0) < dayStart(1) }
        val tomorrow = time.filter {
            (it.fireAtMs ?: 0) >= dayStart(1) && (it.fireAtMs ?: 0) < dayStart(2)
        }
        val later = time.filter { (it.fireAtMs ?: 0) >= dayStart(2) }
        if (today.isNotEmpty()) groups += "Today" to today
        if (tomorrow.isNotEmpty()) groups += "Tomorrow" to tomorrow
        if (later.isNotEmpty()) groups += "Later" to later
        val loc = rows.filter { !it.isActive && it.triggerType == "location" }
        if (loc.isNotEmpty()) groups += "By place" to loc
        return groups
    }

    fun ruleSummary(rule: JSONObject): String {
        val freq = rule.optString("freq")
        val t = rule.optString("time")
        return when (freq) {
            "daily" -> "Every day at $t"
            "weekly" -> {
                val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                val days = rule.optJSONArray("weekdays")
                val picked = (0 until (days?.length() ?: 0)).map { names[days!!.optInt(it).coerceIn(0, 6)] }
                "Every ${picked.joinToString(", ")} at $t"
            }
            "monthly" -> "Monthly on day ${rule.optInt("month_day")} at $t"
            "interval" -> "Every ${rule.optInt("interval_n", 1)} ${rule.optString("interval_unit", "days")}"
            else -> freq
        }
    }

    /** Geofence dispatch: which pending location reminders fire for a
     *  transition ("arrive" on ENTER, "leave" on EXIT) at [placeId].
     *  One-time: fired reminders leave the pending set, so they never
     *  fire twice. Pure so it is unit-testable without Play Services. */
    fun firesFor(reminders: List<Reminder>, placeId: String, transition: String): List<Reminder> =
        reminders.filter {
            it.isPending && it.triggerType == "location" &&
                it.placeId == placeId && it.direction == transition
        }
}
