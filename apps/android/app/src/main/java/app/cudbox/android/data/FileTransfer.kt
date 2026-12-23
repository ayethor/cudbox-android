package app.cudbox.android.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Streams in bounded buffers; hashing covers the same bytes that reach the sink. */
class FileTransfer(private val api: CudBoxApi) {
    suspend fun upload(
        session: AuthSession,
        project: String,
        path: String,
        size: Long,
        mime: String,
        source: () -> InputStream,
        progress: (Long, Long) -> Unit = { _, _ -> },
    ): CloudFile {
        val digest = MessageDigest.getInstance("SHA-256")
        val transferContext = currentCoroutineContext()
        val body = object : RequestBody() {
            override fun contentType() = mime.toMediaTypeOrNull()
            override fun contentLength() = size
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                source().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var sent = 0L
                    while (true) {
                        transferContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        sink.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        sent += count
                        progress(sent, size)
                    }
                }
            }
        }
        val uploaded = api.upload(session, project, path, body).file
        val actual = digest.digest().toHex()
        if (uploaded.sha256.isNotBlank() && !actual.equals(uploaded.sha256, true)) {
            throw IntegrityFailure("Контрольная сумма загрузки не совпала. Обновите список и проверьте файл.")
        }
        return uploaded
    }

    suspend fun download(
        session: AuthSession,
        project: String,
        path: String,
        expectedSize: Long,
        expectedHash: String,
        destination: () -> OutputStream,
        progress: (Long, Long) -> Unit = { _, _ -> },
    ) {
        api.download(session, project, path).use { response ->
            val body = response.body ?: throw IOException("Empty file response")
            val total = if (expectedSize >= 0) expectedSize else body.contentLength()
            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            destination().use { output ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        received += count
                        progress(received, total)
                    }
                }
                output.flush()
            }
            if (total >= 0 && received != total) throw IntegrityFailure("Файл скачан не полностью. Повторите скачивание.")
            if (expectedHash.isNotBlank() && !digest.digest().toHex().equals(expectedHash, true)) {
                throw IntegrityFailure("Файл изменился или повреждён. Обновите список и скачайте снова.")
            }
        }
    }
}

class IntegrityFailure(message: String) : IOException(message)
private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
