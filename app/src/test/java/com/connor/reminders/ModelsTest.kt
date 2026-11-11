package com.connor.reminders

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ModelsTest {

    private fun reminder(
        id: String, status: String, triggerType: String = "time",
        fireAtMs: Long? = null, doneAtMs: Long? = null,
        placeId: String? = null, direction: String? = null,
    ) = Reminder(
        id = id, title = id, body = "", status = status, triggerType = triggerType,
        fireAtMs = fireAtMs, doneAtMs = doneAtMs, placeId = placeId, direction = direction,
    )

    @Test
    fun parsePushAcceptsReminder() {
        val item = Reminder.parsePush(
            """{"kind":"reminder","id":"abc","title":"Take Tylenol","body":"You can take it now"}""",
            nowMs = 1234L,
        )
        assertEquals("abc", item?.id)
        assertEquals("fired", item?.status)
        assertEquals(1234L, item?.firedAtMs)
    }

    @Test
    fun parsePushRejectsOtherKinds() {
        assertNull(Reminder.parsePush("""{"kind":"clock"}""", 0L))
        assertNull(Reminder.parsePush("not json", 0L))
        assertNull(Reminder.parsePush("""{"kind":"reminder","title":"","body":""}""", 0L))
    }

    @Test
    fun apiViewJsonRoundTrip() {
        val raw = """
            {"id":"r1","title":"Trash","body":"take it out","status":"pending",
             "trigger":{"type":"location","place_id":"p1","direction":"arrive"},
             "created_at_ms":5,"updated_at_ms":7}
        """.trimIndent()
        val r = Reminder.fromJson(JSONObject(raw))
        assertEquals("location", r.triggerType)
        assertEquals("p1", r.placeId)
        assertEquals("arrive", r.direction)
        val back = Reminder.fromJson(JSONObject(r.toJson().toString()))
        assertEquals(r, back)
    }

    @Test
    fun pastShowsDoneOnlyWithin30Days() {
        val now = 100 * 86_400_000L
        val state = AppState(
            reminders = listOf(
                reminder("recent", "done", doneAtMs = now - 86_400_000L),
                reminder("old", "done", doneAtMs = now - 40 * 86_400_000L),
                reminder("pending", "pending"),
                reminder("fired", "fired"),
            ),
        )
        assertEquals(listOf("recent"), Views.past(state, now).map { it.id })
    }

    @Test
    fun upcomingGroupsPutFiredFirst() {
        val now = System.currentTimeMillis()
        val state = AppState(
            reminders = listOf(
                reminder("later", "pending", fireAtMs = now + 3 * 86_400_000L),
                reminder("active", "fired", fireAtMs = now - 1000),
                reminder("today", "pending", fireAtMs = now + 1000),
                reminder("done", "done", doneAtMs = now),
            ),
        )
        val groups = Views.upcomingGroups(state, now)
        assertEquals("Overdue", groups.first().first)
        assertEquals(listOf("active"), groups.first().second.map { it.id })
        assertTrue(groups.any { it.first == "Today" && it.second.map { r -> r.id } == listOf("today") })
        assertTrue(groups.any { it.first == "Later" })
    }

    @Test
    fun queueRoundTripAndTempIdRewrite() {
        val create = QueuedOp(
            "POST", "/reminders",
            JSONObject().put("title", "X"), editedAtMs = 42L, tempId = "local-1",
        )
        val done = QueuedOp(
            "POST", "/reminders/local-1/done",
            JSONObject().put("edited_at_ms", 43L), editedAtMs = 43L,
        )
        val restoredCreate = QueuedOp.fromJson(JSONObject(create.toJson().toString()))
        assertEquals(create.method, restoredCreate.method)
        assertEquals("local-1", restoredCreate.tempId)
        val rewritten = QueuedOp.rewriteAll(listOf(create, done), "local-1", "srv-9")
        assertEquals("/reminders/srv-9/done", rewritten[1].path)
        assertNull(rewritten[0].tempId)
    }

    @Test
    fun geofenceDispatchMatchesPlaceAndDirectionOnly() {
        val rows = listOf(
            reminder("a", "pending", triggerType = "location", placeId = "home", direction = "arrive"),
            reminder("b", "pending", triggerType = "location", placeId = "home", direction = "leave"),
            reminder("c", "fired", triggerType = "location", placeId = "home", direction = "arrive"),
            reminder("d", "pending", triggerType = "location", placeId = "work", direction = "arrive"),
        )
        assertEquals(listOf("a"), Views.firesFor(rows, "home", "arrive").map { it.id })
        assertEquals(listOf("b"), Views.firesFor(rows, "home", "leave").map { it.id })
        // one-time: once fired (status fired), never dispatched again
        assertTrue(Views.firesFor(rows, "home", "arrive").none { it.id == "c" })
    }

    @Test
    fun ruleSummaryPlainEnglish() {
        val daily = JSONObject("""{"freq":"daily","time":"09:00"}""")
        assertEquals("Every day at 09:00", Views.ruleSummary(daily))
        val weekly = JSONObject("""{"freq":"weekly","time":"07:30","weekdays":[0,4]}""")
        assertEquals("Every Mon, Fri at 07:30", Views.ruleSummary(weekly))
        val interval = JSONObject("""{"freq":"interval","interval_n":6,"interval_unit":"hours"}""")
        assertEquals("Every 6 hours", Views.ruleSummary(interval))
    }
}
