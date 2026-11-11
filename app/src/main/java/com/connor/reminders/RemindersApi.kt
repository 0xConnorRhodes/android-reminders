package com.connor.reminders

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Minimal blocking client for POST /reminders/push/register; background thread only. */
object RemindersApi {
    fun registerPush(deviceId: String, endpoint: String): Boolean {
        val connection = URL(BuildConfig.API_BASE + "/reminders/push/register").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("x-reminders-token", BuildConfig.REMINDERS_TOKEN)
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.doOutput = true
            val body = JSONObject().put("deviceId", deviceId).put("endpoint", endpoint)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            return connection.responseCode in 200..299
        } catch (e: Exception) {
            return false
        } finally {
            connection.disconnect()
        }
    }

    fun unregisterPush(deviceId: String) {
        val connection = URL(
            BuildConfig.API_BASE + "/reminders/push/register/" + URLEncoder.encode(deviceId, "UTF-8")
        ).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "DELETE"
            connection.setRequestProperty("x-reminders-token", BuildConfig.REMINDERS_TOKEN)
            connection.responseCode
        } catch (e: Exception) {
            // best effort
        } finally {
            connection.disconnect()
        }
    }
}
