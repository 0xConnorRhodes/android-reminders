package com.connor.reminders

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderItemTest {
    @Test
    fun parsePushAcceptsReminder() {
        val item = ReminderItem.parsePush(
            """{"kind":"reminder","id":"abc","title":"Take Tylenol","body":"You can take it now"}""",
            nowMs = 1234L,
        )
        assertEquals("abc", item?.id)
        assertEquals("Take Tylenol", item?.title)
        assertEquals("You can take it now", item?.body)
        assertEquals(1234L, item?.receivedAtMs)
    }

    @Test
    fun parsePushRejectsOtherKinds() {
        assertNull(ReminderItem.parsePush("""{"kind":"clock"}""", 0L))
        assertNull(ReminderItem.parsePush("not json", 0L))
        assertNull(ReminderItem.parsePush("""{"kind":"reminder","title":"","body":""}""", 0L))
    }

    @Test
    fun jsonRoundTrip() {
        val item = ReminderItem("1", "T", "B", 42L)
        val back = ReminderItem.fromJson(JSONObject(item.toJson().toString()))
        assertEquals(item, back)
    }
}
