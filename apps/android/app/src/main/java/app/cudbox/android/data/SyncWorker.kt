package app.cudbox.android.data

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.cudbox.android.CudBoxApplication
import app.cudbox.android.MainActivity
import app.cudbox.android.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Uploads new gallery photos and watched SAF folders. It is additive: removing a photo or
 * document on the phone never deletes the cloud copy, and a failed item is retried next run.
 */
class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val app get() = applicationContext as CudBoxApplication
    private var lastNoticeAt = 0L
    private var lastNoticeText = ""

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = app.sync.values.value
        val manual = inputData.getBoolean(MANUAL, false)
        if (!settings.enabled && !manual) return@withContext Result.success()
        val session = app.store.session() ?: return@withContext Result.success()
        if (settings.userId.isNotBlank() && settings.userId != session.userId) return@withContext Result.success()
        val folders = settings.folders.filter { it.enabled }
        if (!settings.photos && folders.isEmpty()) return@withContext Result.success()

        app.sync.update { it.copy(running = true, lastError = null) }
        val counter = Counter()
        try {
            setForeground(foreground(0, "Подготовка"))
            val indexes = mutableMapOf<String, RemoteIndex>()
            suspend fun index(project: String, prefix: String): RemoteIndex {
                val key = "$project|$prefix"
                return indexes.getOrPut(key) { RemoteIndex(app.api, session, project, prefix).also { it.load() } }
            }
            if (settings.photos) {
                val before = counter.snapshot()
                val photoError = try {
                    syncPhotos(session, settings, index(settings.project.ifBlank { "disk" }, settings.photoPrefix), counter)
                    null
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { counter.fail(error); failureMessage(error) }
                val delta = counter.since(before)
                app.sync.update {
                    it.copy(photoLastRunAt = System.currentTimeMillis(), photoUploaded = delta.uploaded,
                        photoError = photoError ?: if (delta.failed > 0) counter.lastError else null)
                }
            }
            for (folder in folders) {
                val before = counter.snapshot()
                val folderError = try {
                    syncFolder(session, folder, index(folder.project.ifBlank { "disk" }, folder.prefix), counter)
                    null
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { counter.fail(error); failureMessage(error) }
                val delta = counter.since(before)
                app.sync.update { current ->
                    current.copy(folders = current.folders.map { existing ->
                        if (existing.uri == folder.uri) existing.copy(lastRunAt = System.currentTimeMillis(),
                            uploaded = delta.uploaded, skipped = delta.skipped, failed = delta.failed,
                            error = folderError ?: if (delta.failed > 0) counter.lastError else null)
                        else existing
                    })
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            counter.fail(error)
        } finally {
            app.sync.update {
                it.copy(running = false, lastRunAt = System.currentTimeMillis(), lastUploaded = counter.uploaded,
                    lastSkipped = counter.skipped, lastFailed = counter.failed, lastError = counter.lastError)
            }
        }
        Result.success()
    }

    private suspend fun syncPhotos(session: AuthSession, settings: SyncSettings, remote: RemoteIndex, counter: Counter) {
        if (!hasPhotoAccess(applicationContext)) throw SecurityException("Разрешите доступ к фотографиям")
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED,
        )
        val rows = mutableListOf<PhotoRow>()
        app.contentResolver.query(collection, projection, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cursor ->
            val id = cursor.getColumnIndex(MediaStore.Images.Media._ID)
            val name = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
            val size = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
            val mime = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
            val taken = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
            val added = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
            while (cursor.moveToNext() && rows.size < MAX_PHOTOS) {
                val bytes = if (size >= 0) cursor.getLong(size) else -1L
                if (bytes <= 0 || bytes > MAX_FILE_BYTES) continue
                val seconds = if (added >= 0) cursor.getLong(added) else 0L
                val takenAt = if (taken >= 0) cursor.getLong(taken).takeIf { it > 0 } ?: (seconds * 1000) else seconds * 1000
                rows += PhotoRow(
                    id = if (id >= 0) cursor.getLong(id) else continue,
                    name = if (name >= 0) cursor.getString(name) ?: "photo" else "photo",
                    size = bytes,
                    mime = if (mime >= 0) cursor.getString(mime) ?: "image/jpeg" else "image/jpeg",
                    takenAt = takenAt,
                )
            }
        } ?: throw IOException("Не удалось прочитать галерею")
        for (row in rows) {
            if (counter.limitReached()) break
            try {
                val key = "photo:${row.id}"
                val base = app.sync.ledger.path(key) ?: photoCloudPath(settings.photoPrefix, row.takenAt, row.name)
                val target = remote.target(base, row.size)
                if (remote.size(target) == row.size) {
                    app.sync.ledger.put(key, target)
                    counter.skipped++
                    continue
                }
                val uri = ContentUris.withAppendedId(collection, row.id)
                notice("Фото · ${row.name}", 0)
                FileTransfer(app.api).upload(session, settings.project.ifBlank { "disk" }, target, row.size, row.mime,
                    source = { app.contentResolver.openInputStream(uri) ?: throw IOException("Фото больше недоступно") },
                    progress = { sent, total -> notice("Фото · ${row.name}", percent(sent, total)) })
                remote.put(target, row.size)
                app.sync.ledger.put(key, target)
                saveLedger()
                counter.uploaded++
                counter.bytes += row.size
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: ApiFailure) {
                if (error.status == 401) throw error
                counter.fail(error)
            } catch (error: Exception) {
                counter.fail(error)
            }
        }
        saveLedger()
    }

    private suspend fun syncFolder(session: AuthSession, folder: SyncFolder, remote: RemoteIndex, counter: Counter) {
        val tree = Uri.parse(folder.uri)
        val prefix = folder.prefix.ifBlank { "Синхронизация/${syncLeaf(folder.name)}" }
        val documents = collectDocuments(tree)
        for (document in documents) {
            if (counter.limitReached()) break
            try {
                val size = if (document.size > 0) document.size
                    else app.contentResolver.openAssetFileDescriptor(document.uri, "r")?.use { it.length } ?: -1L
                if (size <= 0 || size > MAX_FILE_BYTES) { counter.skipped++; continue }
                val key = "doc:${document.uri}"
                val base = app.sync.ledger.path(key) ?: folderCloudPath(prefix, document.relative)
                val target = remote.target(base, size)
                if (remote.size(target) == size) {
                    app.sync.ledger.put(key, target)
                    counter.skipped++
                    continue
                }
                notice("Папка · ${document.name}", 0)
                FileTransfer(app.api).upload(session, folder.project.ifBlank { "disk" }, target, size, document.mime,
                    source = { app.contentResolver.openInputStream(document.uri) ?: throw IOException("Файл больше недоступен") },
                    progress = { sent, total -> notice("Папка · ${document.name}", percent(sent, total)) })
                remote.put(target, size)
                app.sync.ledger.put(key, target)
                saveLedger()
                counter.uploaded++
                counter.bytes += size
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: ApiFailure) {
                if (error.status == 401) throw error
                counter.fail(error)
            } catch (error: SecurityException) {
                throw error
            } catch (error: Exception) {
                counter.fail(error)
            }
        }
        saveLedger()
    }

    private fun collectDocuments(tree: Uri): List<LocalDocument> {
        val root = DocumentsContract.getTreeDocumentId(tree)
        val pending = ArrayDeque<Pair<String, String>>()
        pending.add(root to "")
        val documents = mutableListOf<LocalDocument>()
        var visited = 0
        while (pending.isNotEmpty() && documents.size < MAX_DOCUMENTS && visited < MAX_VISITED) {
            val (parent, relative) = pending.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            app.contentResolver.query(children, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            ), null, null, null)?.use { cursor ->
                val id = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val name = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mime = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val size = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    visited++
                    if (id < 0) continue
                    val documentId = cursor.getString(id) ?: continue
                    if (name < 0) continue
                    val displayName = cursor.getString(name) ?: continue
                    if (displayName.startsWith(".")) continue
                    val type = if (mime >= 0) cursor.getString(mime).orEmpty() else ""
                    val childRelative = if (relative.isBlank()) syncLeaf(displayName) else "$relative/${syncLeaf(displayName)}"
                    if (type == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.add(documentId to childRelative)
                    } else {
                        documents += LocalDocument(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId),
                            name = displayName,
                            relative = childRelative,
                            size = if (size >= 0 && !cursor.isNull(size)) cursor.getLong(size) else -1L,
                            mime = type.ifBlank { "application/octet-stream" },
                        )
                    }
                }
            }
        }
        return documents
    }

    private fun saveLedger() { runCatching { app.sync.ledger.save() } }

    private fun notice(text: String, percent: Int) {
        val now = System.currentTimeMillis()
        if (now - lastNoticeAt < 850 && text == lastNoticeText) return
        lastNoticeAt = now
        lastNoticeText = text
        setForegroundAsync(foreground(percent, text))
    }

    private fun foreground(percent: Int, text: String): ForegroundInfo {
        val open = PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val cancel = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification = NotificationCompat.Builder(applicationContext, CudBoxApplication.SYNC_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Синхронизация CudBox")
            .setContentText(text)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setContentIntent(open)
            .addAction(0, "Остановить", cancel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(id.hashCode() and 0x7fffffff, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(id.hashCode() and 0x7fffffff, notification)
    }

    private fun percent(sent: Long, total: Long): Int = if (total > 0) ((sent.toDouble() / total) * 100).toInt().coerceIn(0, 99) else -1

    private data class PhotoRow(val id: Long, val name: String, val size: Long, val mime: String, val takenAt: Long)

    private data class LocalDocument(val uri: Uri, val name: String, val relative: String, val size: Long, val mime: String)

    private class Counter {
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var bytes = 0L
        var lastError: String? = null

        fun fail(error: Throwable) {
            failed++
            lastError = failureMessage(error)
        }

        fun limitReached(): Boolean = uploaded >= MAX_UPLOADS || bytes >= MAX_BYTES
        fun snapshot() = Snapshot(uploaded, skipped, failed)
        fun since(before: Snapshot) = Delta(uploaded - before.uploaded, skipped - before.skipped, failed - before.failed)
    }

    private data class Snapshot(val uploaded: Int, val skipped: Int, val failed: Int)
    private data class Delta(val uploaded: Int, val skipped: Int, val failed: Int)

    private class RemoteIndex(
        private val api: CudBoxApi,
        private val session: AuthSession,
        private val project: String,
        private val prefix: String,
    ) {
        private val sizes = mutableMapOf<String, Long>()

        suspend fun load() {
            var offset = 0
            while (offset < MAX_REMOTE_FILES) {
                val page = api.listFiles(session, project, prefix, offset, PAGE)
                page.files.forEach { sizes[it.path] = it.sizeBytes }
                if (page.files.size < PAGE) break
                offset += page.files.size
            }
        }

        fun size(path: String): Long? = sizes[path]
        fun put(path: String, size: Long) { sizes[path] = size }
        fun target(base: String, size: Long): String = uniqueSyncPath(sizes, base, size)
    }

    companion object {
        const val MANUAL = "manual"
        private const val PAGE = 500
        private const val MAX_REMOTE_FILES = 20_000
        private const val MAX_PHOTOS = 20_000
        private const val MAX_DOCUMENTS = 5_000
        private const val MAX_VISITED = 20_000
        private const val MAX_UPLOADS = 200
        private const val MAX_BYTES = 1_500L * 1024 * 1024
        private const val MAX_FILE_BYTES = 2L * 1024 * 1024 * 1024
    }
}
