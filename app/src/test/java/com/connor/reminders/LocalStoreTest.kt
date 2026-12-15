package com.connor.reminders

import android.content.Context
import org.robolectric.RuntimeEnvironment
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Registrar persistence (the door pattern) + offline queue storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalStoreTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun endpointPersistedBeforeRegistrationConfirmed() {
        LocalStore.saveEndpoint(ctx, "https://ntfy.sh/upXYZ")
        // Even with no network, the endpoint survives for the next app open.
        assertEquals("https://ntfy.sh/upXYZ", LocalStore.endpoint(ctx))
        assertTrue(!LocalStore.isRegistered(ctx))
        LocalStore.markRegistered(ctx)
        assertTrue(LocalStore.isRegistered(ctx))
        // A new endpoint invalidates the confirmation.
        LocalStore.saveEndpoint(ctx, "https://ntfy.sh/upNEW")
        assertTrue(!LocalStore.isRegistered(ctx))
        assertEquals("https://ntfy.sh/upNEW", LocalStore.endpoint(ctx))
    }

    @Test
    fun queuePersistsOpsWithEditTimes() {
        LocalStore.saveQueue(ctx, emptyList())
        LocalStore.enqueue(
            ctx,
            QueuedOp("POST", "/reminders/x/done", JSONObject().put("edited_at_ms", 99L), 99L),
        )
        LocalStore.enqueue(ctx, QueuedOp("DELETE", "/reminders/y?edited_at_ms=100", null, 100L))
        val back = LocalStore.queue(ctx)
        assertEquals(2, back.size)
        assertEquals(99L, back[0].editedAtMs)
        assertEquals("/reminders/y?edited_at_ms=100", back[1].path)
    }

    @Test
    fun cacheRoundTripKeepsViews() {
        val state = AppState(
            reminders = listOf(
                Reminder("1", "T", "B", "pending", "time", fireAtMs = 123L),
            ),
            places = listOf(Place("p1", "Home", 30.3, -97.7, 150)),
        )
        LocalStore.saveCache(ctx, state)
        val back = LocalStore.cache(ctx)
        assertEquals(state.reminders, back.reminders)
        assertEquals(state.places, back.places)
    }

    @Test
    fun apiConfigRoundTrip() {
        LocalStore.saveApiConfig(ctx, " https://api.example.com/ ", " tok ")
        assertEquals("https://api.example.com", LocalStore.apiBase(ctx))
        assertEquals("tok", LocalStore.apiToken(ctx))
        assertTrue(LocalStore.isConfigured(ctx))
        // Blank values mean unconfigured: the app runs offline on cache.
        LocalStore.saveApiConfig(ctx, "", "")
        assertEquals(null, LocalStore.apiBase(ctx))
        assertEquals(null, LocalStore.apiToken(ctx))
        assertTrue(!LocalStore.isConfigured(ctx))
    }

    @Test
    fun insideStateIsTriState() {
        val placeId = "p-${System.nanoTime()}"
        assertEquals(null, LocalStore.inside(ctx, placeId))
        LocalStore.setInside(ctx, placeId, true)
        assertEquals(true, LocalStore.inside(ctx, placeId))
        LocalStore.setInside(ctx, placeId, false)
        assertEquals(false, LocalStore.inside(ctx, placeId))
    }
}
