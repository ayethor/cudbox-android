package app.cudbox.android.data

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.net.Socket

class BrowserLoginTest {
    private val token = "dGVzdC1oZWFkZXI.dGVzdC1wYXlsb2Fk.dGVzdC1zaWduYXR1cmU"

    private fun callback(port: Int, query: String, host: String = "127.0.0.1:$port"): String = Socket("127.0.0.1", port).use {
        it.soTimeout = 4000
        it.getOutputStream().write("GET /?$query HTTP/1.1\r\nHost: $host\r\n\r\n".toByteArray())
        it.getInputStream().bufferedReader().readText()
    }

    @Test fun `production loopback handoff accepts this attempt and closes listener`() = runBlocking {
        BrowserLogin().use { login ->
            val port = login.port
            val receive = async(Dispatchers.IO) { login.receiveToken() }
            val response = withContext(Dispatchers.IO) { callback(port, "state=${login.state}&token=$token") }
            assertTrue(response.startsWith("HTTP/1.1 200"))
            assertEquals(token, receive.await())
            assertFalse(response.contains(token))
            assertTrue(runCatching { Socket("127.0.0.1", port).close() }.isFailure)
        }
    }

    @Test fun `wrong state and foreign host do not finish browser login`() = runBlocking {
        BrowserLogin().use { login ->
            val receive = async(Dispatchers.IO) { login.receiveToken() }
            withContext(Dispatchers.IO) {
                assertTrue(callback(login.port, "state=other&token=$token").startsWith("HTTP/1.1 400"))
                assertTrue(callback(login.port, "state=${login.state}&token=$token", "foreign.example").startsWith("HTTP/1.1 400"))
                assertTrue(callback(login.port, "state=${login.state}&token=bad").startsWith("HTTP/1.1 400"))
                callback(login.port, "state=${login.state}&token=$token")
            }
            assertEquals(token, receive.await())
        }
    }

    @Test fun `duplicate state and token values are rejected`() = runBlocking {
        BrowserLogin().use { login ->
            val receive = async(Dispatchers.IO) { login.receiveToken() }
            withContext(Dispatchers.IO) {
                assertTrue(callback(login.port, "state=${login.state}&state=${login.state}&token=$token").startsWith("HTTP/1.1 400"))
                assertTrue(callback(login.port, "state=${login.state}&token=$token&token=$token").startsWith("HTTP/1.1 400"))
                callback(login.port, "state=${login.state}&token=$token")
            }
            assertEquals(token, receive.await())
        }
    }

    @Test fun `cancel and timeout finish the attempt`() = runBlocking {
        BrowserLogin().use { login ->
            val receive = async(Dispatchers.IO) { runCatching { login.receiveToken() }.exceptionOrNull() }
            withContext(Dispatchers.IO) { callback(login.port, "state=${login.state}&error=cancelled") }
            assertTrue(receive.await() is LoginCancelled)
        }
        BrowserLogin().use { login ->
            assertTrue(runCatching { login.receiveToken(0) }.exceptionOrNull() is java.net.SocketTimeoutException)
        }
    }
}
