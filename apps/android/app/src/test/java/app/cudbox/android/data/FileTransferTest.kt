package app.cudbox.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class FileTransferTest {
    private lateinit var server: MockWebServer
    private lateinit var transfer: FileTransfer
    private val session = AuthSession("test-token", "u", "w")

    @Before fun setup() {
        server = MockWebServer().apply { start() }
        transfer = FileTransfer(CudBoxApi(server.url("/"), allowLocalHttpForTests = true))
    }
    @After fun teardown() { server.shutdown() }

    @Test fun `binary upload streams bytes unchanged and verifies server hash`() = runBlocking(Dispatchers.IO) {
        val bytes = ByteArray(190_023) { (it * 31 % 256).toByte() }
        val digest = sha(bytes)
        server.enqueue(MockResponse().setBody("""{"file":{"id":"f","path":"Фото/файл.bin","sizeBytes":${bytes.size},"sha256":"$digest"},"replaced":false}"""))
        var maxRead = 0
        var closed = false
        var progressed = 0L
        transfer.upload(session, "disk", "Фото/файл.bin", bytes.size.toLong(), "application/octet-stream", source = {
            object : ByteArrayInputStream(bytes) {
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int { maxRead = maxOf(maxRead, length); return super.read(buffer, offset, length) }
                override fun close() { closed = true; super.close() }
            }
        }, progress = { sent, _ -> progressed = sent })
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("PUT", request.method)
        assertArrayEquals(bytes, request.body.readByteArray())
        assertTrue(maxRead <= 64 * 1024)
        assertEquals(bytes.size.toLong(), progressed)
        assertTrue(closed)
    }

    @Test fun `upload hash mismatch is never reported as success`() = runBlocking(Dispatchers.IO) {
        server.enqueue(MockResponse().setBody("""{"file":{"id":"f","path":"a.txt","sizeBytes":3,"sha256":"wrong"}}"""))
        val error = runCatching { transfer.upload(session, "disk", "a.txt", 3, "text/plain", { ByteArrayInputStream("abc".toByteArray()) }) }.exceptionOrNull()
        assertTrue(error is IntegrityFailure)
    }

    @Test fun `download verifies bytes and SHA256 before completing`() = runBlocking(Dispatchers.IO) {
        val bytes = ByteArray(270_019) { (it % 251).toByte() }
        server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
        val output = ByteArrayOutputStream()
        transfer.download(session, "disk", "binary.dat", bytes.size.toLong(), sha(bytes), { output })
        assertArrayEquals(bytes, output.toByteArray())
    }

    @Test fun `download with changed server bytes fails integrity check`() = runBlocking(Dispatchers.IO) {
        server.enqueue(MockResponse().setBody("changed"))
        val error = runCatching { transfer.download(session, "disk", "a.txt", 7, sha("original".toByteArray()), { ByteArrayOutputStream() }) }.exceptionOrNull()
        assertTrue(error is IntegrityFailure)
    }

    @Test fun `truncated download fails even when no digest is available`() = runBlocking(Dispatchers.IO) {
        server.enqueue(MockResponse().setBody("short"))
        val error = runCatching { transfer.download(session, "disk", "a.txt", 100, "", { ByteArrayOutputStream() }) }.exceptionOrNull()
        assertTrue(error is IntegrityFailure)
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
