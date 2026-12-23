package app.cudbox.android.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.AtomicFile
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
data class SyncFolder(
    val uri: String,
    val name: String,
    val project: String = "disk",
    val prefix: String = "",
    val enabled: Boolean = true,
    val lastRunAt: Long = 0,
    val uploaded: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val error: String? = null,
)

@Serializable
data class SyncSettings(
    val enabled: Boolean = false,
    val photos: Boolean = false,
    val wifiOnly: Boolean = true,
    val userId: String = "",
    val workspaceId: String = "",
    val project: String = "disk",
    val photoPrefix: String = "Фото",
    val running: Boolean = false,
    val lastRunAt: Long = 0,
    val lastUploaded: Int = 0,
    val lastSkipped: Int = 0,
    val lastFailed: Int = 0,
    val lastError: String? = null,
    val photoLastRunAt: Long = 0,
    val photoUploaded: Int = 0,
    val photoError: String? = null,
    val folders: List<SyncFolder> = emptyList(),
)

/** Sync state is separate from appearance and survives an app restart, never a reinstall. */
class SyncStore(context: Context) {
    private val preferences = context.getSharedPreferences("cudbox.sync", Context.MODE_PRIVATE)
    private val loaded = runCatching {
        preferences.getString(KEY, null)?.let { AppJson.decodeFromString<SyncSettings>(it) }
    }.getOrNull() ?: SyncSettings()
    private val mutable = MutableStateFlow(loaded.copy(running = false))
    val values = mutable.asStateFlow()
    val ledger = SyncLedger(File(context.noBackupFilesDir, "sync-ledger.json"))

    init {
        // A fresh process means any previous foreground run died with the old one.
        if (loaded.running) persist(mutable.value)
    }

    @Synchronized
    fun update(transform: (SyncSettings) -> SyncSettings): SyncSettings {
        val next = transform(mutable.value)
        persist(next)
        mutable.value = next
        return next
    }

    /** Adopts the signed-in account and forgets another person's folders. */
    @Synchronized
    fun bind(userId: String, workspaceId: String, project: String): SyncSettings {
        val current = mutable.value
        if (current.userId.isNotBlank() && current.userId != userId) {
            val fresh = SyncSettings(userId = userId, workspaceId = workspaceId, project = project.ifBlank { "disk" })
            persist(fresh)
            mutable.value = fresh
            return fresh
        }
        if (current.userId == userId && current.workspaceId == workspaceId && current.project == project) return current
        val next = current.copy(userId = userId, workspaceId = workspaceId, project = project.ifBlank { "disk" })
        persist(next)
        mutable.value = next
        return next
    }

    private fun persist(value: SyncSettings) {
        preferences.edit().putString(KEY, AppJson.encodeToString(value)).apply()
    }

    private companion object { const val KEY = "settings" }
}

/** Remembers which local item already owns a cloud path, so edits update instead of duplicate. */
class SyncLedger(private val file: File) {
    private var loaded: MutableMap<String, String>? = null

    @Synchronized
    fun path(key: String): String? = entries()[key]

    @Synchronized
    fun put(key: String, path: String) { entries()[key] = path }

    @Synchronized
    fun save() {
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(AppJson.encodeToString(entries().toMap()).toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            throw error
        }
    }

    private fun entries(): MutableMap<String, String> = loaded ?: runCatching {
        if (!file.exists()) mutableMapOf()
        else AppJson.decodeFromString<Map<String, String>>(String(AtomicFile(file).readFully(), Charsets.UTF_8)).toMutableMap()
    }.getOrDefault(mutableMapOf()).also { loaded = it }
}

object SyncScheduler {
    const val PERIODIC_WORK = "cudbox.sync.periodic"
    const val MANUAL_WORK = "cudbox.sync.manual"
    const val TAG = "cudbox.sync"

    fun apply(context: Context, settings: SyncSettings) {
        val manager = WorkManager.getInstance(context)
        if (!settings.enabled) {
            manager.cancelUniqueWork(PERIODIC_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS, 30, TimeUnit.MINUTES)
            .setConstraints(constraints(settings.wifiOnly))
            .setInputData(workDataOf(SyncWorker.MANUAL to false))
            .addTag(TAG)
            .build()
        manager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun now(context: Context, settings: SyncSettings) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints(settings.wifiOnly))
            .setInputData(workDataOf(SyncWorker.MANUAL to true))
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(MANUAL_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    private fun constraints(wifiOnly: Boolean) = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()
}

fun hasPhotoAccess(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 34 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED) return true
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

fun photoPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

fun syncFolderName(context: Context, uri: Uri): String = runCatching {
    val document = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    context.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: "Папка"

/** A leaf that is safe for the cloud path grammar on every file system. */
fun syncLeaf(name: String): String = name.replace('\\', '_').replace('/', '_').trim().trim('.').take(180).ifBlank { "file" }

fun photoCloudPath(prefix: String, takenAtMillis: Long, name: String): String {
    val leaf = if (name.isBlank()) "photo_$takenAtMillis" else syncLeaf(name)
    return "${prefix.trimEnd('/')}/$leaf"
}

fun folderCloudPath(prefix: String, relative: String): String =
    (prefix.trimEnd('/') + "/" + relative.split('/').filter { it.isNotBlank() }.joinToString("/") { syncLeaf(it) }).trimStart('/')

/**
 * Picks a free cloud name. The same name with the same size is the same file and is reused;
 * a different size gets a numbered suffix so a new local file never overwrites an old one.
 */
fun uniqueSyncPath(remoteSizes: Map<String, Long>, base: String, size: Long): String {
    if (remoteSizes[base] == null || remoteSizes[base] == size) return base
    val slash = base.lastIndexOf('/')
    val directory = if (slash >= 0) base.substring(0, slash + 1) else ""
    val name = base.substring(slash + 1)
    val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
    val stem = name.substring(0, dot)
    val extension = name.substring(dot)
    var number = 2
    while (true) {
        val candidate = "$directory$stem ($number)$extension"
        val existing = remoteSizes[candidate] ?: return candidate
        if (existing == size) return candidate
        number++
    }
}
