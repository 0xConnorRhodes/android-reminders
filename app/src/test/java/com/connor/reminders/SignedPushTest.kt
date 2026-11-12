package com.connor.reminders

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The full push gate: signature, kind, target device, single use.
 * Reminder pushes have no expiration. Uses the shared backend vectors
 * and the matching test public key.
 */
@RunWith(RobolectricTestRunner::class)
class SignedPushTest {
    private fun raw(
        payload: String = ReminderTestVectors.PAYLOAD,
        sig: String = ReminderTestVectors.SIGNATURE,
    ) = JSONObject().put("signed", payload).put("sig", sig).toString()

    private fun parse(
        rawBody: String,
        device: String = "test-device",
        used: Set<String> = emptySet(),
    ) = SignedPush.parse(
        rawBody, device, isUsed = { it in used },
        publicKeyB64 = ReminderTestVectors.PUBLIC_KEY_B64,
    )

    @Test
    fun validPushParses() {
        val push = parse(raw())
        assertEquals("test-message-1", push.messageId)
        assertEquals("test-reminder-1", push.reminderId)
        assertEquals("Take Tylenol", push.title)
        val receivedAt = 1760000100000L
        val item = push.toReminder(receivedAt)
        assertEquals("fired", item.status)
        assertEquals(receivedAt, item.firedAtMs)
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
        val tampered = "u" + ReminderTestVectors.SIGNATURE.substring(1)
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
            parse(raw(launchPayload, launchSig))
            fail("expected Malformed")
        } catch (e: PushReject.Malformed) {
            assertEquals("malformed: not a reminder payload", e.reason)
        }
    }
}
