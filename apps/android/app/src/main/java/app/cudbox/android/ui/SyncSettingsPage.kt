package app.cudbox.android.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.cudbox.android.data.SyncFolder
import app.cudbox.android.data.SyncSettings
import app.cudbox.android.data.hasPhotoAccess
import app.cudbox.android.data.photoPermission
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the sync page can change; kept separate so the screen can render in tests. */
data class SyncActions(
    val setEnabled: (Boolean) -> Unit = {},
    val setPhotos: (Boolean) -> Unit = {},
    val photosDenied: () -> Unit = {},
    val addFolder: (android.net.Uri) -> Unit = {},
    val removeFolder: (SyncFolder) -> Unit = {},
    val setFolderEnabled: (SyncFolder, Boolean) -> Unit = { _, _ -> },
    val setWifiOnly: (Boolean) -> Unit = {},
    val syncNow: () -> Unit = {},
)

@Composable
fun SyncSettingsPage(sync: SyncSettings, actions: SyncActions) {
    val context = LocalContext.current
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) actions.addFolder(uri)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (hasPhotoAccess(context)) actions.setPhotos(true) else actions.photosDenied()
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    Column(Modifier.padding(bottom = 20.dp)) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3D9BFF), Color(0xFF0B63D6)))).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(46.dp).background(Color.White.copy(alpha = .18f), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                    Icon(CudIcons.Sync, null, Modifier.size(24.dp), tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text("Синхронизация", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(syncStatusText(sync), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .84f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Switch(sync.enabled, { enabled -> askNotifications(); actions.setEnabled(enabled) }, colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White, checkedTrackColor = Color.White.copy(alpha = .34f),
                    uncheckedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = .22f),
                    uncheckedBorderColor = Color.White.copy(alpha = .44f)))
            }
            Spacer(Modifier.height(12.dp))
            Text(if (sync.enabled) "Фото и папки сохраняются в фоне, даже когда приложение закрыто."
                else "Включите, чтобы не потерять снимки и документы.",
                color = Color.White.copy(alpha = .86f), style = MaterialTheme.typography.bodySmall)
        }
        SettingsCaption("ЧТО СОХРАНЯТЬ")
        SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
            ToggleRow("Фотографии", photoStatus(sync), sync.photos) { value ->
                when {
                    !value -> actions.setPhotos(false)
                    hasPhotoAccess(context) -> actions.setPhotos(true)
                    else -> permission.launch(photoPermission())
                }
            }
            if (sync.photoError != null) Text(sync.photoError, color = CudColors.Error, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp))
            HorizontalDivider(Modifier.padding(start = 20.dp), color = CudColors.Line)
            if (sync.folders.isEmpty()) {
                Text("Добавьте папку с документами или снимками — новые файлы появятся в облаке.",
                    style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
            }
            sync.folders.forEach { folder ->
                SyncFolderRow(folder, actions)
                HorizontalDivider(Modifier.padding(start = 54.dp), color = CudColors.Line)
            }
            ActionRow(CudIcons.CreateNewFolder, "Добавить папку", "Любая папка на телефоне") { folderPicker.launch(null) }
        }
        SettingsCaption("ПРАВИЛА")
        SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
            ToggleRow("Только безлимитная сеть", "Не расходовать мобильный трафик", sync.wifiOnly) { value ->
                actions.setWifiOnly(value)
            }
        }
        Button(onClick = { askNotifications(); actions.syncNow() }, enabled = !sync.running && (sync.photos || sync.folders.any { it.enabled }),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp).fillMaxWidth().heightIn(min = 50.dp),
            shape = RoundedCornerShape(14.dp)) {
            if (sync.running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Icon(CudIcons.Sync, null, Modifier.size(19.dp))
            Spacer(Modifier.width(9.dp))
            Text(if (sync.running) "Синхронизация…" else "Синхронизировать сейчас")
        }
        if (sync.lastRunAt > 0) Text("Последний запуск: ${syncMoment(sync.lastRunAt)}" +
            if (sync.lastUploaded > 0) " · отправлено ${syncCount(sync.lastUploaded)}" else "",
            style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
            modifier = Modifier.padding(horizontal = 24.dp))
        if (sync.lastError != null) Text(sync.lastError, color = CudColors.Error, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
        Text("Удаление на телефоне не удаляет облачную копию. Журнал синхронизации хранится только на этом устройстве.",
            style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
    }
}

@Composable
private fun SyncFolderRow(folder: SyncFolder, actions: SyncActions) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(CudIcons.Folder, null, Modifier.size(22.dp), tint = CudColors.Muted)
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(folderStatus(folder), style = MaterialTheme.typography.bodySmall,
                color = if (folder.error != null) CudColors.Error else CudColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Switch(folder.enabled, { actions.setFolderEnabled(folder, it) })
        IconButton({ actions.removeFolder(folder) }) {
            Icon(CudIcons.Close, "Убрать папку", Modifier.size(18.dp), tint = CudColors.Muted)
        }
    }
}

private fun photoStatus(sync: SyncSettings): String = when {
    sync.photoError != null -> sync.photoError
    sync.photos && sync.photoLastRunAt > 0 -> "Обновлено ${syncMoment(sync.photoLastRunAt)}"
    sync.photos -> "Ждёт первой синхронизации"
    else -> "Снимки из галереи телефона"
}

private fun folderStatus(folder: SyncFolder): String = when {
    folder.error != null -> folder.error
    folder.lastRunAt == 0L -> if (folder.enabled) "Ещё не синхронизировалась" else "Выключена"
    folder.uploaded > 0 -> "${syncCount(folder.uploaded)} · ${syncMoment(folder.lastRunAt)}"
    else -> "Обновлено ${syncMoment(folder.lastRunAt)}"
}

fun syncStatusText(sync: SyncSettings): String {
    if (sync.running) return "Синхронизация…"
    val error = sync.lastError ?: sync.photoError ?: sync.folders.firstOrNull { it.error != null }?.error
    if (error != null) return error
    if (!sync.enabled) return if (sync.lastRunAt > 0) "Выключена · ${syncMoment(sync.lastRunAt)}" else "Резервная копия фото и папок"
    val last = maxOf(sync.lastRunAt, sync.photoLastRunAt, sync.folders.maxOfOrNull { it.lastRunAt } ?: 0L)
    if (last == 0L) return "Включена · ждёт первой синхронизации"
    return "Обновлено ${syncMoment(last)}" + if (sync.lastUploaded > 0) " · ${syncCount(sync.lastUploaded)}" else ""
}

fun syncMoment(time: Long): String {
    if (time <= 0) return "ещё не запускалась"
    val diff = (System.currentTimeMillis() - time).coerceAtLeast(0)
    return when {
        diff < 60_000 -> "только что"
        diff < 3_600_000 -> "${diff / 60_000} мин назад"
        diff < 86_400_000 -> "${diff / 3_600_000} ч назад"
        else -> runCatching {
            Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru")))
        }.getOrDefault("давно")
    }
}

fun syncCount(count: Int): String = when {
    count % 10 == 1 && count % 100 != 11 -> "$count файл"
    count % 10 in 2..4 && count % 100 !in 12..14 -> "$count файла"
    else -> "$count файлов"
}
