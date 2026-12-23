package app.cudbox.android.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.cudbox.android.CudBoxApplication
import app.cudbox.android.MainActivity
import app.cudbox.android.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class LocalDocument(val name: String, val size: Long, val mime: String)

fun documentInfo(context: Context, uri: Uri): LocalDocument {
    var name = "Файл"
    var size = -1L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
        }
    }
    return LocalDocument(validateLeaf(name), size, context.contentResolver.getType(uri) ?: "application/octet-stream")
}

class TransferWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val app get() = applicationContext as CudBoxApplication
    private var lastProgressAt = 0L
    private val fileName get() = inputData.getString(NAME) ?: "Файл"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val uri = inputData.getString(URI)?.let(Uri::parse) ?: return@withContext Result.failure()
        val downloading = inputData.getString(DIRECTION) == "download"
        var destinationCreated = false
        try {
            val session = app.store.session()?.takeIf {
                it.userId == inputData.getString(USER) && it.generation == inputData.getString(GENERATION)
            }?.copy(workspaceId = inputData.getString(WORKSPACE).orEmpty())
                ?: throw IllegalArgumentException("Войдите снова, чтобы передать файл")
            require(uri.scheme == "content" || (!downloading && ownsStagedFile(uri))) { "Нет доступа к выбранному файлу" }
            val project = requireNotNull(inputData.getString(PROJECT))
            val path = requireNotNull(inputData.getString(PATH))
            setForeground(foregroundInfo(0))
            setProgress(workDataOf(NAME to fileName, DIRECTION to if (downloading) "download" else "upload", PROGRESS to 0))
            if (downloading) {
                destinationCreated = true
                download(session, project, path, uri)
            } else {
                upload(session, project, path, uri)
            }
            Result.success(workDataOf(NAME to fileName, DIRECTION to if (downloading) "download" else "upload"))
        } catch (error: CancellationException) {
            if (destinationCreated) deleteDestination(uri)
            throw error
        } catch (error: Exception) {
            if (destinationCreated) deleteDestination(uri)
            Result.failure(workDataOf(NAME to fileName, ERROR to when (error) {
                is SecurityException -> "Доступ к файлу закончился. Выберите его снова."
                is IntegrityFailure -> error.message
                else -> failureMessage(error)
            }))
        } finally {
            if (ownsStagedFile(uri)) File(requireNotNull(uri.path)).delete()
        }
    }

    private suspend fun upload(session: AuthSession, project: String, path: String, uri: Uri) {
        val size = inputData.getLong(SIZE, -1)
        val mime = inputData.getString(MIME) ?: "application/octet-stream"
        FileTransfer(app.api).upload(session, project, path, size, mime,
            source = { applicationContext.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open selected document") },
            progress = ::progress)
    }

    private suspend fun download(session: AuthSession, project: String, path: String, uri: Uri) {
        FileTransfer(app.api).download(session, project, path, inputData.getLong(SIZE, -1), inputData.getString(SHA256).orEmpty(),
            destination = { applicationContext.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open destination document") },
            progress = ::progress)
    }

    private fun progress(bytes: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (now - lastProgressAt < 500 && bytes != total) return
        lastProgressAt = now
        val percent = if (total > 0) ((bytes.toDouble() / total) * 100).toInt().coerceIn(0, 99) else -1
        setProgressAsync(workDataOf(NAME to fileName, PROGRESS to percent, BYTES to bytes,
            DIRECTION to inputData.getString(DIRECTION)))
        setForegroundAsync(foregroundInfo(percent))
    }

    private fun foregroundInfo(percent: Int): ForegroundInfo {
        val open = PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val cancel = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification = NotificationCompat.Builder(applicationContext, CudBoxApplication.TRANSFER_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (inputData.getString(DIRECTION) == "download") "Скачивание файла" else "Загрузка в CudBox")
            .setContentText(fileName)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setContentIntent(open)
            .addAction(0, "Отменить", cancel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(id.hashCode() and 0x7fffffff, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(id.hashCode() and 0x7fffffff, notification)
    }

    private fun ownsStagedFile(uri: Uri): Boolean = uri.scheme == "file" && runCatching {
        File(requireNotNull(uri.path)).canonicalFile.parentFile == File(applicationContext.cacheDir, "shared-uploads").canonicalFile
    }.getOrDefault(false)

    private fun deleteDestination(uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(applicationContext.contentResolver, uri) }
    }

    companion object {
        const val TAG = "cudbox.transfer"
        const val URI = "uri"
        const val USER = "user"
        const val GENERATION = "generation"
        const val WORKSPACE = "workspace"
        const val PROJECT = "project"
        const val PATH = "path"
        const val NAME = "name"
        const val SIZE = "size"
        const val MIME = "mime"
        const val SHA256 = "sha256"
        const val DIRECTION = "direction"
        const val PROGRESS = "progress"
        const val BYTES = "bytes"
        const val ERROR = "error"
        fun sessionTag(session: AuthSession) = "cudbox.session.${session.generation}"
    }
}
