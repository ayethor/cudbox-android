package app.cudbox.android.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.cudbox.android.AppState
import app.cudbox.android.CudBoxApplication
import app.cudbox.android.data.CloudFile
import app.cudbox.android.data.failureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilePreview(file: CloudFile, state: AppState, onDismiss: () -> Unit,
    onDownload: (CloudFile) -> Unit, onShare: (CloudFile) -> Unit,
    onStar: (CloudFile) -> Unit = {}, onDelete: (CloudFile) -> Unit = {}) {
    val app = LocalContext.current.applicationContext as CudBoxApplication
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val motion = LocalMotionAllowed.current
    val reveal by animateFloatAsState(if (entered || !motion) 1f else 0f, tween(220), label = "preview.enter")
    val gallery = remember(state.files, file.id) {
        state.files.filter { it.isImage && it.sizeBytes <= 20L * 1024 * 1024 }.sortedByDescending { it.createdAt }
            .let { list -> if (list.any { it.id == file.id }) list else listOf(file) }
    }
    val initial = gallery.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial) { gallery.size.coerceAtLeast(1) }
    val current = gallery.getOrNull(pager.currentPage) ?: file
    var text by remember(file.id) { mutableStateOf<String?>(null) }
    var error by remember(file.id) { mutableStateOf<String?>(null) }
    val canReadText = file.sizeBytes <= 256 * 1024 && (file.contentType.startsWith("text/") ||
        file.contentType in setOf("application/json", "application/xml", "application/yaml"))
    LaunchedEffect(file.id, state.session?.generation) {
        if (canReadText && state.session != null) {
            try {
                text = app.api.download(state.session, file.projectSlug, file.path).use { response ->
                    withContext(Dispatchers.IO) {
                        val body = requireNotNull(response.body)
                        val bytes = body.byteStream().use { input ->
                            val output = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (output.size() <= 256 * 1024) {
                                val count = input.read(buffer, 0, minOf(buffer.size, 256 * 1024 + 1 - output.size()))
                                if (count < 0) break
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        }
                        require(bytes.size <= 256 * 1024) { "Файл слишком большой для просмотра" }
                        String(bytes, Charsets.UTF_8)
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failureMessage(failure) }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().graphicsLayer { alpha = reveal; scaleX = .985f + .015f * reveal; scaleY = scaleX }) {
            Scaffold(topBar = {
                TopAppBar(title = {
                    Column {
                        Text(current.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(previewMoment(current.createdAt), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                    }
                }, navigationIcon = { IconButton(onClick = onDismiss) { Icon(CudIcons.Close, "Закрыть просмотр") } },
                    actions = {
                        IconButton({ onStar(current) }, enabled = state.account?.workspace?.can("file.write") == true) {
                            Icon(if (current.starredAt != null) CudIcons.Star else CudIcons.StarOutline, "Добавить в избранное",
                                tint = if (current.starredAt != null) Color(0xFFE9A20F) else CudColors.Muted, modifier = Modifier.size(23.dp))
                        }
                        IconButton({ onDownload(current) }) { Icon(CudIcons.Download, "Скачать файл", tint = CudColors.Blue, modifier = Modifier.size(23.dp)) }
                    })
            }, bottomBar = {
                PreviewActions(current, state, onShare = { onShare(current) }, onStar = { onStar(current) },
                    onDownload = { onDownload(current) }, onDelete = { onDelete(current) })
            }) { padding ->
                Column(Modifier.padding(padding).fillMaxSize()) {
                    when {
                        current.isImage -> Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                            HorizontalPager(pager, Modifier.fillMaxSize(), key = { gallery[it].id }) { page ->
                                SecurePhoto(gallery[page], state.session, Modifier.fillMaxSize(), fit = true)
                            }
                            if (gallery.size > 1) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)
                                .background(Color.Black.copy(alpha = .52f), CircleShape).padding(horizontal = 11.dp, vertical = 5.dp)) {
                                Text("${pager.currentPage + 1} / ${gallery.size}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        current.isVideo -> Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            FileGlyph(current, Modifier.size(110.dp))
                            Spacer(Modifier.height(22.dp))
                            Text(current.name, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(8.dp))
                            Text("Скачайте видео, чтобы открыть его в плеере телефона.", style = MaterialTheme.typography.bodyMedium, color = CudColors.Muted)
                        }
                        canReadText -> when {
                            error != null -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(error!!, color = CudColors.Error, modifier = Modifier.padding(24.dp)) }
                            text == null -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            else -> Text(text!!, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp))
                        }
                        else -> Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            FileGlyph(file, Modifier.size(110.dp))
                            Spacer(Modifier.height(24.dp))
                            Text(file.name, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(10.dp))
                            Text("Скачайте файл, чтобы открыть его в приложении на телефоне.", style = MaterialTheme.typography.bodyMedium, color = CudColors.Muted)
                        }
                    }
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                        Text(current.path, style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${formatBytes(current.sizeBytes)} · ${formatDate(current.createdAt)} · версия ${current.version}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewActions(file: CloudFile, state: AppState, onShare: () -> Unit, onStar: () -> Unit, onDownload: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
        PreviewAction(CudIcons.Share, "Поделиться", enabled = state.account?.workspace?.can("share.create") == true, onClick = onShare)
        PreviewAction(if (file.starredAt != null) CudIcons.Star else CudIcons.StarOutline, "В избранное",
            enabled = state.account?.workspace?.can("file.write") == true, onClick = onStar, tint = if (file.starredAt != null) Color(0xFFE9A20F) else null)
        PreviewAction(CudIcons.Download, "Скачать", onClick = onDownload)
        PreviewAction(CudIcons.DeleteOutline, "Удалить", enabled = state.account?.workspace?.can("file.delete") == true, onClick = onDelete, danger = true)
    }
}

@Composable
private fun RowScope.PreviewAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true,
    onClick: () -> Unit, danger: Boolean = false, tint: Color? = null) {
    val color = when { !enabled -> CudColors.Muted.copy(alpha = .35f); danger -> CudColors.Error; else -> tint ?: CudColors.Ink }
    Column(Modifier.weight(1f).heightIn(min = 54.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

private fun previewMoment(iso: String): String = runCatching {
    val time = Instant.parse(iso).atZone(ZoneId.systemDefault())
    time.format(DateTimeFormatter.ofPattern("d MMMM yyyy 'г.' · HH:mm", Locale.forLanguageTag("ru")))
}.getOrDefault("")
