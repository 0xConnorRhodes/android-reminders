package com.connor.reminders

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Minimal blocking JSON client for the reminders API; background
 *  threads only. Returns (status, body); status 0 means the request
 *  never landed (offline). The base URL and token come from the
 *  on-device Settings (LocalStore), loaded by [configure]; nothing is
 *  baked into the build, and while unconfigured every request reports
 *  status 0, so the app runs on its cache exactly as it does offline. */
object ApiClient {
    @Volatile private var base: String? = null
    @Volatile private var token: String? = null

    /** Load the API configuration from the on-device settings. Entry
     *  points call this before network use. */
    fun configure(ctx: Context) {
        base = LocalStore.apiBase(ctx)
        token = LocalStore.apiToken(ctx)
    }

    fun isConfigured(): Boolean = base != null && token != null

    fun request(method: String, path: String, body: JSONObject?): Pair<Int, JSONObject?> {
        val b = base ?: return 0 to null
        val t = token ?: return 0 to null
        val connection = URL(b + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("x-reminders-token", t)
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.readBytes()?.toString(Charsets.UTF_8)
            return code to text?.let { runCatching { JSONObject(it) }.getOrNull() }
        } catch (e: Exception) {
            return 0 to null
        } finally {
            connection.disconnect()
        }
    }

    fun getState(): Pair<Int, JSONObject?> = request("GET", "/reminders", null)

    fun registerPush(deviceId: String, endpoint: String, timezone: String): Boolean {
        val body = JSONObject().put("deviceId", deviceId).put("endpoint", endpoint)
            .put("timezone", timezone)
        return request("POST", "/reminders/push/register", body).first in 200..299
    }

    fun reportTimezone(deviceId: String, timezone: String): Boolean =
        request(
            "POST", "/reminders/device/timezone",
            JSONObject().put("deviceId", deviceId).put("timezone", timezone),
        ).first in 200..299

    fun unregisterPush(deviceId: String) {
        request("DELETE", "/reminders/push/register/" + URLEncoder.encode(deviceId, "UTF-8"), null)
    }

    /** Report the outcome of a verified push (notified | failed) so the
     *  backend can attach it to the delivery record. Best effort: a lost
     *  report never blocks the notification path. */
    fun reportPushResult(messageId: String, deviceId: String, status: String, reason: String): Boolean {
        val body = JSONObject().put("messageId", messageId).put("deviceId", deviceId)
            .put("status", status).put("reason", reason)
        return request("POST", "/reminders/push/result", body).first in 200..299
    }
}
