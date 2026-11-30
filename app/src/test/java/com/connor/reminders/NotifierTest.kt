package com.connor.reminders

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotifierTest {
    @Test
    fun notificationShowsOnlyTaglineWithDoneAndSnooze() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val r = Reminder(
            id = "rich-1",
            title = "Filter change finished: shut off, drain, and test",
            body = MarkdownTest.SAMPLE,
            status = "fired", triggerType = "time",
        )
        Notifier.post(ctx, r)
        val manager = ctx.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(manager).allNotifications.single { it.id == r.id.hashCode() }
        val n: Notification = posted.notification
        assertEquals(r.title, n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        // The long note never goes in the notification: no text, no big text.
        assertNull(n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertNull(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString())
        assertEquals(listOf("Done", "Snooze 20m"), n.actions.map { it.title.toString() })
        // Tapping opens the detail for this reminder.
        val intent = shadowOf(n.contentIntent).savedIntent
        assertEquals(r.id, intent.getStringExtra(Notifier.EXTRA_ID))
    }
}
