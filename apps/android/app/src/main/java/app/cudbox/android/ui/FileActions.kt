package app.cudbox.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.cudbox.android.AppState
import app.cudbox.android.data.CloudFile

data class FileCommands(val open: () -> Unit = {}, val download: () -> Unit = {}, val share: () -> Unit = {},
    val star: () -> Unit = {}, val select: () -> Unit = {}, val move: () -> Unit = {}, val copy: () -> Unit = {}, val rename: () -> Unit = {}, val delete: () -> Unit = {})

@Composable
fun FileActions(file: CloudFile, state: AppState, commands: FileCommands) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            FileGlyph(file, Modifier.size(44.dp))
            Column(Modifier.weight(1f)) { Text(file.name, style = MaterialTheme.typography.titleMedium); Text(formatBytes(file.sizeBytes), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FileQuickAction(CudIcons.Download, "Скачать", !state.busy, commands.download, Modifier.weight(1f))
            if (state.account?.workspace?.can("share.create") == true) FileQuickAction(CudIcons.Share, "Поделиться", !state.busy, commands.share, Modifier.weight(1f))
            if (state.account?.workspace?.can("file.write") == true) FileQuickAction(if (file.starredAt == null) CudIcons.StarOutline else CudIcons.Star, "Избранное", !state.busy, commands.star, Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        ActionRow(CudIcons.Visibility, "Открыть", onClick = commands.open)
        ActionRow(CudIcons.CheckCircleOutline, "Выбрать", onClick = commands.select)
        if (state.account?.workspace?.can("file.write") == true && file.projectSlug == state.account.disk.slug) {
            ActionRow(CudIcons.Move, "Переместить", enabled = !state.busy, onClick = commands.move)
            ActionRow(CudIcons.Copy, "Копировать", enabled = !state.busy, onClick = commands.copy)
            ActionRow(CudIcons.Edit, "Переименовать", enabled = !state.busy, onClick = commands.rename)
        }
        if (state.account?.workspace?.can("file.delete") == true) {
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = CudColors.Line)
            ActionRow(CudIcons.DeleteOutline, "В корзину", enabled = !state.busy, danger = true, onClick = commands.delete)
        }
    }
}

@Composable
private fun FileQuickAction(icon: ImageVector, title: String, enabled: Boolean, action: () -> Unit, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(CudColors.Surface).clickable(enabled = enabled, onClick = action).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Icon(icon, null, Modifier.size(23.dp), tint = CudColors.Ink)
        Text(title, style = MaterialTheme.typography.bodySmall)
    }
}
