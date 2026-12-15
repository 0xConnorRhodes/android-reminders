package com.connor.reminders

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.util.UUID

/** Offline-first sync. Every user action (1) mutates the cached state
 *  optimistically, (2) appends a QueuedOp stamped with when the edit was
 *  MADE, and (3) tries to flush. The backend applies most-recent-edit-wins:
 *  a stale queued op comes back 409, is dropped, and the next refresh
 *  converges the cache to the server copy. All functions are blocking;
 *  call from an IO thread. */
object SyncEngine {
    private const val TAG = "RemindersSync"

    fun tempId(): String = "local-${UUID.randomUUID()}"

    // -- optimistic cache mutation helpers --------------------------------------

    private fun mutate(ctx: Context, f: (AppState) -> AppState) {
        LocalStore.saveCache(ctx, f(LocalStore.cache(ctx)))
    }

    fun upsertReminder(ctx: Context, r: Reminder) = mutate(ctx) { st ->
        st.copy(reminders = listOf(r) + st.reminders.filterNot { it.id == r.id })
    }

    fun removeReminder(ctx: Context, id: String) = mutate(ctx) { st ->
        st.copy(reminders = st.reminders.filterNot { it.id == id })
    }

    fun upsertSeries(ctx: Context, s: Series) = mutate(ctx) { st ->
        st.copy(series = listOf(s) + st.series.filterNot { it.id == s.id })
    }

    fun removeSeries(ctx: Context, id: String) = mutate(ctx) { st ->
        st.copy(series = st.series.filterNot { it.id == id })
    }

    fun upsertPlace(ctx: Context, p: Place) = mutate(ctx) { st ->
        st.copy(places = listOf(p) + st.places.filterNot { it.id == p.id })
    }

    fun removePlace(ctx: Context, id: String) = mutate(ctx) { st ->
        st.copy(places = st.places.filterNot { it.id == id })
    }

    private fun enqueueAndFlush(ctx: Context, op: QueuedOp) {
        LocalStore.enqueue(ctx, op)
        flush(ctx)
    }

    private fun editedBody(extra: JSONObject? = null, editedAt: Long): JSONObject {
        val b = extra ?: JSONObject()
        b.put("edited_at_ms", editedAt)
        return b
    }

    // -- actions -------------------------------------------------------------------

    fun done(ctx: Context, reminder: Reminder) {
        val now = System.currentTimeMillis()
        upsertReminder(ctx, reminder.copy(status = "done", doneAtMs = now, updatedAtMs = now))
        enqueueAndFlush(ctx, QueuedOp("POST", "/reminders/${reminder.id}/done", editedBody(editedAt = now), now))
    }

    fun reopen(ctx: Context, reminder: Reminder) {
        val now = System.currentTimeMillis()
        val back = if (reminder.firedAtMs != null) "fired" else "pending"
        upsertReminder(ctx, reminder.copy(status = back, doneAtMs = null, updatedAtMs = now))
        enqueueAndFlush(ctx, QueuedOp("POST", "/reminders/${reminder.id}/reopen", editedBody(editedAt = now), now))
    }

    fun snooze(ctx: Context, reminder: Reminder, minutes: Int) {
        val now = System.currentTimeMillis()
        val until = now + minutes * 60_000L
        upsertReminder(
            ctx,
            reminder.copy(status = "pending", fireAtMs = until, firedAtMs = null, updatedAtMs = now),
        )
        enqueueAndFlush(
            ctx,
            QueuedOp(
                "POST", "/reminders/${reminder.id}/snooze",
                editedBody(JSONObject().put("minutes", minutes), now), now,
            ),
        )
    }

    fun reportFired(ctx: Context, reminder: Reminder) {
        val now = System.currentTimeMillis()
        upsertReminder(ctx, reminder.copy(status = "fired", firedAtMs = now, updatedAtMs = now))
        enqueueAndFlush(
            ctx,
            QueuedOp(
                "POST", "/reminders/${reminder.id}/fired",
                editedBody(JSONObject().put("fired_at_ms", now), now), now,
            ),
        )
    }

    fun skip(ctx: Context, reminder: Reminder) {
        val now = System.currentTimeMillis()
        removeReminder(ctx, reminder.id)
        enqueueAndFlush(ctx, QueuedOp("POST", "/reminders/${reminder.id}/skip", editedBody(editedAt = now), now))
    }

    fun deleteReminder(ctx: Context, reminder: Reminder) {
        val now = System.currentTimeMillis()
        removeReminder(ctx, reminder.id)
        enqueueAndFlush(
            ctx,
            QueuedOp("DELETE", "/reminders/${reminder.id}?edited_at_ms=$now", null, now),
        )
    }

    fun saveReminder(ctx: Context, reminder: Reminder, isNew: Boolean) {
        val now = System.currentTimeMillis()
        val body = JSONObject()
            .put("title", reminder.title).put("body", reminder.body)
            .put(
                "trigger",
                JSONObject().put("type", reminder.triggerType).apply {
                    if (reminder.triggerType == "time") put("fire_at_ms", reminder.fireAtMs ?: now)
                    else {
                        put("place_id", reminder.placeId ?: "")
                        put("direction", reminder.direction ?: "arrive")
                    }
                },
            )
        if (isNew) {
            body.put("client_id", reminder.id) // idempotent create: safe to retry
            upsertReminder(ctx, reminder.copy(updatedAtMs = now))
            enqueueAndFlush(
                ctx,
                QueuedOp("POST", "/reminders", editedBody(body, now), now, tempId = reminder.id),
            )
        } else {
            upsertReminder(ctx, reminder.copy(updatedAtMs = now))
            enqueueAndFlush(
                ctx,
                QueuedOp("PUT", "/reminders/${reminder.id}", editedBody(body, now), now),
            )
        }
    }

    fun saveSeries(ctx: Context, series: Series, isNew: Boolean) {
        val now = System.currentTimeMillis()
        val body = JSONObject().put("title", series.title).put("body", series.body)
            .put("rule", series.rule)
        if (isNew) {
            body.put("client_id", series.id) // idempotent create: safe to retry
            upsertSeries(ctx, series.copy(updatedAtMs = now))
            enqueueAndFlush(
                ctx,
                QueuedOp("POST", "/reminders/series", editedBody(body, now), now, tempId = series.id),
            )
        } else {
            upsertSeries(ctx, series.copy(updatedAtMs = now))
            enqueueAndFlush(
                ctx,
                QueuedOp("PUT", "/reminders/series/${series.id}", editedBody(body, now), now),
            )
        }
    }

    fun setSeriesPaused(ctx: Context, series: Series, paused: Boolean) {
        val now = System.currentTimeMillis()
        upsertSeries(ctx, series.copy(paused = paused, updatedAtMs = now))
        enqueueAndFlush(
            ctx,
            QueuedOp(
                "POST",
                "/reminders/series/${series.id}/${if (paused) "pause" else "resume"}",
                editedBody(editedAt = now), now,
            ),
        )
    }

    fun deleteSeries(ctx: Context, series: Series) {
        val now = System.currentTimeMillis()
        removeSeries(ctx, series.id)
        mutate(ctx) { st ->
            st.copy(reminders = st.reminders.filterNot { it.seriesId == series.id && it.isPending })
        }
        enqueueAndFlush(
            ctx,
            QueuedOp("DELETE", "/reminders/series/${series.id}?edited_at_ms=$now", null, now),
        )
    }

    fun savePlace(ctx: Context, place: Place, isNew: Boolean) {
        val now = System.currentTimeMillis()
        val body = JSONObject().put("name", place.name).put("lat", place.lat)
            .put("lng", place.lng).put("radius_m", place.radiusM).put("address", place.address)
        if (isNew) {
            body.put("client_id", place.id) // idempotent create: safe to retry
            upsertPlace(ctx, place.copy(updatedAtMs = now))
            enqueueAndFlush(
                ctx,
                QueuedOp("POST", "/reminders/places", editedBody(body, now), now, tempId = place.id),
            )
        } else {
            upsertPlace(ctx, place.copy(updatedAtMs = now))
            enqueueAndFlush(
                ctx,
                QueuedOp("PUT", "/reminders/places/${place.id}", editedBody(body, now), now),
            )
        }
    }

    /** Returns blocking reminders when the backend refuses (409 in use),
     *  an empty list on success, or null when offline (op stays queued is
     *  NOT used for place delete: deleting a place needs a live answer). */
    fun deletePlace(ctx: Context, place: Place): List<Reminder>? {
        ApiClient.configure(ctx)
        val now = System.currentTimeMillis()
        val (code, resp) = ApiClient.request(
            "DELETE", "/reminders/places/${place.id}?edited_at_ms=$now", null,
        )
        return when {
            code in 200..299 -> {
                removePlace(ctx, place.id)
                emptyList()
            }
            code == 409 -> {
                val arr = resp?.optJSONObject("detail")?.optJSONArray("in_use_by")
                (0 until (arr?.length() ?: 0)).mapNotNull {
                    arr?.optJSONObject(it)?.let(Reminder::fromJson)
                }
            }
            else -> null
        }
    }

    // -- flush / refresh --------------------------------------------------------------

    /** Execute queued ops in order. Stops at the first offline failure.
     *  409/404 drop the op (a newer edit already won). Create responses
     *  rewrite temp ids in the cache and in the remaining queue. */
    fun flush(ctx: Context) {
        ApiClient.configure(ctx)
        var ops = LocalStore.queue(ctx)
        var i = 0
        var dirty = false
        while (i < ops.size) {
            val op = ops[i]
            val (code, resp) = ApiClient.request(op.method, op.path, op.body)
            when {
                code == 0 -> break // offline; keep this and the rest queued
                code in 200..299 -> {
                    dirty = true
                    val realId = if (op.tempId != null) {
                        resp?.optString("id")?.ifBlank { null }
                    } else null
                    if (op.tempId != null && realId != null) {
                        rewriteTempId(ctx, op.tempId, realId, if (op.path.contains("series")) "series" else if (op.path.contains("places")) "place" else "reminder")
                        ops = QueuedOp.rewriteAll(ops, op.tempId, realId)
                        LocalStore.saveQueue(ctx, ops)
                    }
                    i++
                }
                code == 409 || code == 404 -> {
                    Log.i(TAG, "dropping queued op ${op.method} ${op.path}: HTTP $code (newer edit won)")
                    dirty = true
                    i++
                }
                else -> {
                    Log.w(TAG, "queued op ${op.method} ${op.path} failed HTTP $code; keeping queued")
                    break
                }
            }
        }
        LocalStore.saveQueue(ctx, ops.drop(i.coerceAtMost(ops.size)))
        if (dirty) refresh(ctx)
    }

    private fun rewriteTempId(ctx: Context, tempId: String, realId: String, kind: String) {
        mutate(ctx) { st ->
            when (kind) {
                "series" -> st.copy(
                    series = st.series.map { if (it.id == tempId) it.copy(id = realId) else it },
                    reminders = st.reminders.map { if (it.seriesId == tempId) it.copy(seriesId = realId) else it },
                )
                "place" -> st.copy(
                    places = st.places.map { if (it.id == tempId) it.copy(id = realId) else it },
                    reminders = st.reminders.map { if (it.placeId == tempId) it.copy(placeId = realId) else it },
                )
                else -> st.copy(reminders = st.reminders.map { if (it.id == tempId) it.copy(id = realId) else it })
            }
        }
    }

    /** Pull the server state into the cache. Queued (unsynced) optimistic
     *  entries survive: temp-id entities are kept and reapplied on top. */
    fun refresh(ctx: Context): Boolean {
        ApiClient.configure(ctx)
        reportTimezoneIfChanged(ctx)
        val (code, resp) = ApiClient.getState()
        if (code !in 200..299 || resp == null) return false
        val server = AppState.fromJson(resp)
        val queued = LocalStore.queue(ctx)
        if (queued.isEmpty()) {
            LocalStore.saveCache(ctx, server)
        } else {
            val local = LocalStore.cache(ctx)
            val tempReminders = local.reminders.filter { r -> queued.any { it.tempId == r.id } }
            val tempSeries = local.series.filter { s -> queued.any { it.tempId == s.id } }
            val tempPlaces = local.places.filter { p -> queued.any { it.tempId == p.id } }
            LocalStore.saveCache(
                ctx,
                server.copy(
                    reminders = server.reminders + tempReminders.filter { t -> server.reminders.none { it.id == t.id } },
                    series = server.series + tempSeries.filter { t -> server.series.none { it.id == t.id } },
                    places = server.places + tempPlaces.filter { t -> server.places.none { it.id == t.id } },
                ),
            )
        }
        return true
    }

    fun reportTimezoneIfChanged(ctx: Context) {
        ApiClient.configure(ctx)
        val tz = LocalStore.currentTimezone()
        if (LocalStore.reportedTimezone(ctx) == tz) return
        val endpoint = LocalStore.endpoint(ctx)
        val ok = if (endpoint != null) {
            ApiClient.registerPush(LocalStore.deviceId(ctx), endpoint, tz)
        } else {
            ApiClient.reportTimezone(LocalStore.deviceId(ctx), tz)
        }
        if (ok) {
            LocalStore.markTimezoneReported(ctx, tz)
            if (endpoint != null) LocalStore.markRegistered(ctx)
        }
    }
}
