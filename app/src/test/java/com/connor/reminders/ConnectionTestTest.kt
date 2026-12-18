package com.connor.reminders

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import kotlin.concurrent.thread

/** ConnectionTest against a one-shot fake HTTP server on localhost:
 *  the request line and token header go out as the sync path sends
 *  them, with the values handed to the probe (saved or not), and the
 *  raw status and body come back. */
class ConnectionTestTest {

    private class FakeServer(status: Int, body: String) {
        val requests = mutableListOf<String>()
        private val socket = ServerSocket(0)
        val baseUrl: String get() = "http://127.0.0.1:${socket.localPort}"

        init {
            thread(isDaemon = true) {
                while (true) {
                    val conn = try {
                        socket.accept()
                    } catch (e: Exception) {
                        return@thread
                    }
                    conn.use {
                        val reader = BufferedReader(InputStreamReader(it.getInputStream()))
                        val sb = StringBuilder()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            sb.append(line).append('\n')
                        }
                        synchronized(requests) { requests.add(sb.toString()) }
                        val bytes = body.toByteArray()
                        val head = ("HTTP/1.1 $status X\r\nContent-Type: application/json\r\n" +
                            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
                            .toByteArray()
                        it.getOutputStream().write(head + bytes)
                        it.getOutputStream().flush()
                    }
                }
            }
        }

        fun lastRequest(): String = synchronized(requests) { requests.last() }
    }

    @Test
    fun correctValuesShowOkAndRawBody() = runBlocking {
        val server = FakeServer(200, """{"reminders":[],"series":[],"places":[]}""")
        // Trailing slash and surrounding space, as a paste might carry:
        // the probe normalizes the way Save does.
        val result = ConnectionTest.reminders(" ${server.baseUrl}/ ", " token-123 ")
        assertTrue(result, result.startsWith("OK: HTTP 200"))
        assertTrue(result, result.contains(""""reminders":[]"""))
        val req = server.lastRequest()
        assertTrue(req, req.startsWith("GET /reminders "))
        assertTrue(req, req.contains("x-reminders-token: token-123"))
    }

    @Test
    fun wrongTokenShowsRawError() = runBlocking {
        val server = FakeServer(401, """{"error":"unauthorized"}""")
        val result = ConnectionTest.reminders(server.baseUrl, "wrong")
        assertTrue(result, result.startsWith("Failed: HTTP 401"))
        assertTrue(result, result.contains("unauthorized"))
        val req = server.lastRequest()
        assertTrue(req, req.contains("x-reminders-token: wrong"))
    }

    @Test
    fun blankFieldsSendNoRequestAndSaySo() = runBlocking {
        val result = ConnectionTest.reminders("", "")
        assertTrue(result, result.startsWith("Failed:"))
        assertTrue(result, result.contains("API base URL"))
        assertTrue(result, result.contains("API token"))
        assertTrue(result, result.contains("No request was sent."))
    }

    @Test
    fun invalidUrlShowsRawExceptionInsteadOfThrowing() = runBlocking {
        // No scheme: URL construction throws MalformedURLException
        // before any request is made. The probe must return it as
        // the raw result, not throw.
        val result = ConnectionTest.reminders("example.invalid", "token-123")
        assertTrue(result, result.startsWith("Failed: java.net.MalformedURLException"))
    }

    @Test
    fun unreachableServerShowsRawException() = runBlocking {
        // Port 1 on localhost refuses connections.
        val result = ConnectionTest.reminders("http://127.0.0.1:1", "token-123")
        assertTrue(result, result.startsWith("Failed: java.net.ConnectException"))
    }
}
