package com.connor.reminders

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Settings "Test connection" probe. It makes the same kind of request
 * the sync path makes (GET /reminders with the x-reminders-token
 * header), with the values currently entered in the form, saved or
 * not, and returns a plain-text result for the UI: the raw HTTP
 * status and body, or the raw exception. Nothing is sanitized into a
 * friendly message; the point is to see exactly what the server said.
 *
 * The probe takes the field values as arguments and never touches
 * the saved configuration, so a pasted value can be verified before
 * Save. The values are normalized the way Save normalizes them
 * (trimmed, trailing slash dropped from the base URL), so the test
 * exercises what would actually be stored.
 */
object ConnectionTest {

    suspend fun reminders(base: String, token: String): String {
        val missing = listOfNotNull(
            "API base URL".takeIf { base.isBlank() },
            "API token".takeIf { token.isBlank() },
        )
        if (missing.isNotEmpty()) {
            return "Failed: ${missing.joinToString(", ")} is blank. No request was sent."
        }
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                // Building the URL is inside the try: a base URL with
                // no scheme throws here, and that exception is the
                // raw result the user needs to see.
                val url = URL(base.trim().trimEnd('/') + "/reminders")
                connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("x-reminders-token", token.trim())
                connection.setRequestProperty("Accept", "application/json")
                val code = connection.responseCode
                val stream =
                    if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
                val shown = if (body.length > MAX_BODY_CHARS) {
                    body.take(MAX_BODY_CHARS) +
                        "\n[body truncated at $MAX_BODY_CHARS chars]"
                } else {
                    body
                }
                val verdict = if (code in 200..299) "OK" else "Failed"
                "$verdict: HTTP $code ${connection.responseMessage.orEmpty()}\n$shown"
                    .trimEnd()
            } catch (e: Exception) {
                val cause = e.cause?.let {
                    "\nCaused by: ${it.javaClass.name}: ${it.message}"
                } ?: ""
                "Failed: ${e.javaClass.name}: ${e.message}$cause"
            } finally {
                connection?.disconnect()
            }
        }
    }

    private const val MAX_BODY_CHARS = 2000
}
