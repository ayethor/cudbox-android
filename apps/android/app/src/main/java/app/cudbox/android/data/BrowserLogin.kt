package app.cudbox.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Production /app-auth handoff, bound to this attempt and to loopback only.
 * No callback URL is logged, persisted, or passed through an Android Intent.
 * The returned credential is checked with /me before saving a session.
 */
class BrowserLogin : Closeable {
    val state = random()
    private val listener = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 1000 }
    val port: Int get() = listener.localPort
    @Volatile private var closed = false

    fun browserUrl(): String = "https://my-cudbox.cv/app-auth".toHttpUrl().newBuilder()
        .addQueryParameter("port", port.toString()).addQueryParameter("state", state)
        .build().toString()

    suspend fun receiveToken(timeoutMs: Long = 5 * 60_000): String = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutMs
        try {
            while (!closed && System.currentTimeMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                val socket = try { listener.accept() } catch (_: java.net.SocketTimeoutException) { continue }
                socket.use { connection ->
                    if (!connection.inetAddress.isLoopbackAddress) return@use
                    connection.soTimeout = 3000
                    val raw = runCatching { readHeader(connection) }.getOrNull() ?: return@use
                    val requestLine = raw.lineSequence().firstOrNull().orEmpty().split(' ')
                    if (requestLine.size != 3 || requestLine[0] != "GET") { reply(connection, 400, "Некорректный запрос"); return@use }
                    val host = raw.lineSequence().firstOrNull { it.startsWith("Host:", true) }?.substringAfter(':')?.trim()
                    if (host != "127.0.0.1:$port" && host != "localhost:$port") { reply(connection, 400, "Некорректный адрес"); return@use }
                    val target = runCatching { "http://127.0.0.1:$port${requestLine[1]}".toHttpUrl() }.getOrNull()
                    if (target == null || target.encodedPath != "/" || target.queryParameterValues("state").size != 1 ||
                        !MessageDigest.isEqual(target.queryParameter("state").orEmpty().toByteArray(), state.toByteArray())) {
                        reply(connection, 400, "Эта попытка входа не относится к приложению"); return@use
                    }
                    if (target.queryParameter("error") != null) { reply(connection, 200, "Вход отменён. Вернитесь в CudBox."); throw LoginCancelled() }
                    val token = target.queryParameter("token")
                    if (token == null || !token.matches(Regex("^[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+$")) ||
                        token.length !in 32..6000 || target.queryParameterValues("token").size != 1) {
                        reply(connection, 400, "Не получен вход в аккаунт. Начните вход заново в CudBox."); return@use
                    }
                    reply(connection, 200, "Вход передан приложению CudBox. Вернитесь в приложение.")
                    return@withContext token
                }
            }
            throw java.net.SocketTimeoutException("Browser login timed out")
        } finally { close() }
    }

    override fun close() { closed = true; runCatching { listener.close() } }

    private fun readHeader(socket: Socket): String {
        val input = socket.getInputStream()
        val output = java.io.ByteArrayOutputStream()
        while (output.size() < 8192) {
            val next = input.read()
            if (next < 0) break
            output.write(next)
            val bytes = output.toByteArray()
            if (bytes.size >= 4 && bytes.takeLast(4) == listOf(13.toByte(), 10.toByte(), 13.toByte(), 10.toByte())) return output.toString("US-ASCII")
        }
        throw java.io.IOException("Invalid browser callback")
    }

    private fun reply(socket: Socket, status: Int, message: String) {
        val body = "<!doctype html><html lang=ru><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>CudBox</title><body style='font:16px system-ui;padding:32px;line-height:1.5'><h1>CudBox</h1><p>$message</p></body></html>".toByteArray(Charsets.UTF_8)
        socket.getOutputStream().apply {
            write("HTTP/1.1 $status ${if (status == 200) "OK" else "Bad Request"}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            write(body); flush()
        }
    }

    companion object {
        private fun random(): String = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
        private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}

class LoginCancelled : java.io.IOException("Вход отменён")
