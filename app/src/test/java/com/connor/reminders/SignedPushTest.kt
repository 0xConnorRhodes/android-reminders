package com.connor.reminders

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The full push gate: signature, kind, expiry, target device, single
 * use. Uses the shared backend vectors (payload iat 1760000000000, exp
 * 1760086400000) and the matching test public key.
 */
@RunWith(RobolectricTestRunner::class)
class SignedPushTest {
    private val nowInWindow = 1760000100000L

    private fun raw(
        payload: String = ReminderTestVectors.PAYLOAD,
        sig: String = ReminderTestVectors.SIGNATURE,
    ) = JSONObject().put("signed", payload).put("sig", sig).toString()

    private fun parse(
        rawBody: String,
        now: Long = nowInWindow,
        device: String = "test-device",
        used: Set<String> = emptySet(),
    ) = SignedPush.parse(
        rawBody, now, device, isUsed = { it in used },
        publicKeyB64 = ReminderTestVectors.PUBLIC_KEY_B64,
    )

    @Test
    fun validPushParses() {
        val push = parse(raw())
        assertEquals("test-message-1", push.messageId)
        assertEquals(1760086400000L, push.expiresAtMs)
        assertEquals("test-reminder-1", push.reminderId)
        assertEquals("Take Tylenol", push.title)
        val item = push.toReminder(nowInWindow)
        assertEquals("fired", item.status)
        assertEquals(nowInWindow, item.firedAtMs)
    }

    @Test
    fun expiredIsRefused() {
        try {
            parse(raw(), now = 1760086400001L)
            fail("expected Expired")
        } catch (e: PushReject.Expired) {
            assertEquals("expired", e.reason)
        }
    }

    @Test
    fun replayedIdIsRefused() {
        try {
            parse(raw(), used = setOf("test-message-1"))
            fail("expected Replay")
        } catch (e: PushReject.Replay) {
            assertEquals("replay", e.reason)
        }
    }

    @Test
    fun wrongDeviceIsRefused() {
        try {
            parse(raw(), device = "some-other-device")
            fail("expected WrongDevice")
        } catch (e: PushReject.WrongDevice) {
            assertEquals("wrong device", e.reason)
        }
    }

    @Test
    fun badSignatureIsRefused() {
        val tampered = ReminderTestVectors.SIGNATURE.replaceFirst("g", "h")
        try {
            parse(raw(sig = tampered))
            fail("expected BadSignature")
        } catch (e: PushReject.BadSignature) {
            assertEquals("bad signature", e.reason)
        }
    }

    @Test
    fun unsignedLegacyPayloadIsRefused() {
        // The pre-signing fan-out shape: plain JSON, no envelope.
        try {
            parse("""{"kind":"reminder","id":"abc","title":"Take Tylenol","body":"now"}""")
            fail("expected Malformed")
        } catch (e: PushReject.Malformed) {
            assertEquals("malformed: missing signed/sig", e.reason)
        }
    }

    @Test
    fun launchPayloadIsRefused() {
        // A correctly signed payload of the wrong kind (the launcher
        // vector, same test keypair) must not act as a reminder.
        val launchPayload =
            "{\"device\":\"test-device\",\"exp\":1760000300000,\"iat\":1760000000000," +
                "\"id\":\"test-command-1\",\"intent\":{\"action\":\"android.intent.action.VIEW\"," +
                "\"data\":\"google.navigation:q=1600%20Amphitheatre%20Parkway\"," +
                "\"package\":\"com.google.android.apps.maps\"},\"kind\":\"launch\",\"v\":1}"
        val launchSig =
            "uckh6/Oq6Aj1lpCQirbd0kEWPr6Io0MpPwEAC6SueDrvg7r2fHgnlYFeMsoNnAqmuWMTI/SY34nZeYWNc4g4Dg=="
        try {
            parse(raw(launchPayload, launchSig), now = 1760000100000L)
            fail("expected Malformed")
        } catch (e: PushReject.Malformed) {
            assertEquals("malformed: not a reminder payload", e.reason)
        }
    }
}
