package com.connor.reminders

import android.util.Base64
import org.json.JSONObject

/**
 * The backend's public signing key for reminder pushes (Ed25519, raw
 * 32 bytes, base64). Public keys are not secrets: this constant is the
 * trust anchor the app verifies every reminder push against. The
 * matching private key exists only on the API service (a server-side secret). Rotating the key means a new constant here
 * plus a new server-side value, shipped together.
 */
object RemindersKeys {
    const val SIGNING_PUBLIC_KEY_B64 = "tUwrZjkCXb6RAyQtKk66BY21+xy23Ijs6/3B3EAsOc4="
}

/** A verified reminder push, parsed from the signed payload. */
data class VerifiedPush(
    val messageId: String,
    val issuedAtMs: Long,
    val expiresAtMs: Long,
    val deviceId: String,
    val reminderId: String,
    val title: String,
    val body: String,
) {
    fun toReminder(nowMs: Long): Reminder = Reminder(
        id = reminderId,
        title = title.ifBlank { body },
        body = body,
        status = "fired",
        triggerType = "time",
        firedAtMs = nowMs,
        updatedAtMs = nowMs,
    )
}

/** Why a push payload was refused. Refusals are silent: no
 *  notification, no report back to the backend, only a log line. */
sealed class PushReject(val reason: String) : Exception(reason) {
    class Malformed(msg: String) : PushReject("malformed: $msg")
    class BadSignature : PushReject("bad signature")
    class Expired : PushReject("expired")
    class WrongDevice : PushReject("wrong device")
    class Replay : PushReject("replay")
}

object SignedPush {
    /**
     * Parse and verify a push body {"signed": "<payload json>", "sig":
     * "<base64 ed25519>"}. The signature covers the exact UTF-8 bytes
     * of the `signed` string, so no canonicalization is needed here.
     * Checks, in order: signature, kind, message id, expiry, target
     * device, single use. [publicKeyB64] is injectable for tests;
     * production uses [RemindersKeys]. Throws [PushReject] on refusal.
     */
    fun parse(
        raw: String,
        nowMs: Long,
        expectedDeviceId: String,
        isUsed: (String) -> Boolean,
        publicKeyB64: String = RemindersKeys.SIGNING_PUBLIC_KEY_B64,
    ): VerifiedPush {
        val body = try {
            JSONObject(raw)
        } catch (e: Exception) {
            throw PushReject.Malformed("body is not JSON")
        }
        val signed = body.optString("signed", "")
        val sigB64 = body.optString("sig", "")
        if (signed.isBlank() || sigB64.isBlank()) throw PushReject.Malformed("missing signed/sig")
        val publicKey = try {
            Base64.decode(publicKeyB64, Base64.DEFAULT)
        } catch (e: Exception) {
            throw PushReject.Malformed("bad public key")
        }
        val signature = try {
            Base64.decode(sigB64, Base64.DEFAULT)
        } catch (e: Exception) {
            throw PushReject.Malformed("bad signature encoding")
        }
        if (!Ed25519.verify(publicKey, signed.toByteArray(Charsets.UTF_8), signature)) {
            throw PushReject.BadSignature()
        }
        val payload = try {
            JSONObject(signed)
        } catch (e: Exception) {
            throw PushReject.Malformed("payload is not JSON")
        }
        if (payload.optString("kind") != "reminder") {
            throw PushReject.Malformed("not a reminder payload")
        }
        val id = payload.optString("id", "")
        if (id.isBlank()) throw PushReject.Malformed("missing message id")
        val exp = payload.optLong("exp", 0)
        if (exp <= 0) throw PushReject.Malformed("missing expiry")
        if (nowMs > exp) throw PushReject.Expired()
        val device = payload.optString("device", "")
        if (device.isNotBlank() && device != expectedDeviceId) throw PushReject.WrongDevice()
        if (isUsed(id)) throw PushReject.Replay()
        val reminder = payload.optJSONObject("reminder")
            ?: throw PushReject.Malformed("missing reminder")
        val reminderId = reminder.optString("id", "")
        if (reminderId.isBlank()) throw PushReject.Malformed("missing reminder id")
        val title = reminder.optString("title")
        val text = reminder.optString("body")
        if (title.isBlank() && text.isBlank()) {
            throw PushReject.Malformed("reminder has no title or body")
        }
        return VerifiedPush(
            messageId = id,
            issuedAtMs = payload.optLong("iat", 0),
            expiresAtMs = exp,
            deviceId = device,
            reminderId = reminderId,
            title = title,
            body = text,
        )
    }
}
