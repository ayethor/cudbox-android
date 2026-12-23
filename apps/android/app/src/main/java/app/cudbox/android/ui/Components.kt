package app.cudbox.android.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cudbox.android.R
import app.cudbox.android.data.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun CloudLogo(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.brand_mark), "CudBox", modifier, contentScale = ContentScale.Fit,
        colorFilter = if (LocalDarkTheme.current) ColorFilter.tint(Color.White) else null)
}

/** The storage mark on the overview: a white cloud on a lit blue tile. */
@Composable
fun CloudDriveBadge(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(Color(0xFF64BEFF), Color(0xFF0B6CE8)))), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent))))
        Icon(CudIcons.CloudFilled, null, Modifier.fillMaxSize(.54f), tint = Color.White)
    }
}

@Composable
fun BrandLockup(modifier: Modifier = Modifier, small: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CloudLogo(Modifier.size(if (small) 34.dp else 42.dp, if (small) 26.dp else 31.dp))
        Text("CudBox", fontFamily = MiSans, style = if (small) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
    }
}

private fun artwork(name: String, fallback: Int = R.drawable.glass_file_unknown): Int {
    return brandArtwork[name] ?: fallback
}

private data class FolderPalette(val tab: Color, val body: Color, val edge: Color)

private fun folderPalette(tint: FolderTint): FolderPalette = when (tint) {
    FolderTint.Amber -> FolderPalette(Color(0xFFE5A53B), Color(0xFFF6C15B), Color(0xFFD9942B))
    FolderTint.Blue -> FolderPalette(Color(0xFF3D7EDB), Color(0xFF6FA8F5), Color(0xFF2E6AC2))
    FolderTint.Mint -> FolderPalette(Color(0xFF3F9E86), Color(0xFF72C7B2), Color(0xFF328B74))
    FolderTint.Violet -> FolderPalette(Color(0xFF7A63D8), Color(0xFFA794F2), Color(0xFF6850C4))
    FolderTint.Rose -> FolderPalette(Color(0xFFC95F85), Color(0xFFEE8FAE), Color(0xFFB54C73))
    FolderTint.Graphite -> FolderPalette(Color(0xFF5B6472), Color(0xFF8A94A3), Color(0xFF4A5360))
}

@Composable
fun FolderGlyph(modifier: Modifier = Modifier, mint: Boolean = false, count: Int = 0) {
    val pack = LocalAppPreferences.current.artwork
    val palette = folderPalette(LocalAppPreferences.current.folderTint)
    if (pack == ArtworkPack.Flat) {
        Box(modifier.drawWithCache {
            val tab = Path().apply {
                    moveTo(3f, 12f); quadraticTo(3f, 8f, 7f, 8f); lineTo(19f, 8f)
                    quadraticTo(21f, 8f, 22.5f, 10f); lineTo(25f, 13f); lineTo(41f, 13f)
                    quadraticTo(45f, 13f, 45f, 17f); lineTo(45f, 36f); lineTo(3f, 36f); close()
            }
            val factor = minOf(size.width, size.height) / 48f
            onDrawBehind { scale(factor, factor, pivot = Offset.Zero) {
                drawPath(tab, palette.tab)
                drawRoundRect(palette.body, topLeft = Offset(3f, 16f), size = Size(42f, 25f), cornerRadius = CornerRadius(4f))
                drawRoundRect(palette.edge.copy(alpha = .28f), topLeft = Offset(3f, 38f), size = Size(42f, 3f), cornerRadius = CornerRadius(2f))
                drawRoundRect(Color.White.copy(alpha = .16f), topLeft = Offset(6f, 19f), size = Size(36f, 2f), cornerRadius = CornerRadius(1f))
            }
            }
        })
    } else if (pack == ArtworkPack.Outline) {
        Icon(CudIcons.FolderOpen, null, modifier, tint = palette.body)
    } else {
        val asset = "${if (pack == ArtworkPack.Frosted) "frost" else "glass"}_folder_${if (mint) "mint" else "blue"}_${if (count == 0) "empty" else if (count < 5) "light" else "full"}"
        ArtworkImage(artwork(asset), modifier)
    }
}

@Composable
fun FolderIllustration(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        FolderGlyph(Modifier.size(80.dp), count = 2)
    }
}

@Composable
fun StateIllustration(kind: String, modifier: Modifier = Modifier) {
    if (LocalAppPreferences.current.artwork in setOf(ArtworkPack.Flat, ArtworkPack.Outline)) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Box(Modifier.size(88.dp).background(CudColors.Surface, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
                if (kind == "folder") FolderGlyph(Modifier.size(48.dp))
                else Icon(when (kind) { "gallery" -> CudIcons.PhotoLibrary; "search" -> CudIcons.Search; "trash" -> CudIcons.DeleteOutline; "star" -> CudIcons.StarOutline; "mail" -> CudIcons.Mail; else -> CudIcons.Link }, null,
                    Modifier.size(35.dp), tint = CudColors.Muted)
            }
        }
    } else if (kind == "folder") FolderIllustration(modifier)
    else Image(painterResource(artwork("glass_empty_$kind")), null, modifier, contentScale = ContentScale.Fit)
}

fun fileKind(file: CloudFile): String = when {
    file.isImage -> "image"
    file.isVideo -> "video"
    file.contentType.startsWith("audio/") -> "audio"
    file.contentType.contains("pdf") -> "pdf"
    file.name.substringAfterLast('.').lowercase() in setOf("zip", "rar", "7z", "tar", "gz") -> "zip"
    file.name.substringAfterLast('.').lowercase() in setOf("xls", "xlsx", "csv") -> "sheet"
    file.name.substringAfterLast('.').lowercase() in setOf("ppt", "pptx", "key") -> "slides"
    file.name.substringAfterLast('.').lowercase() in setOf("doc", "docx", "odt", "rtf") -> "doc"
    file.name.substringAfterLast('.').lowercase() in setOf("kt", "ts", "js", "py", "rs", "java", "html", "css") -> "code"
    file.name.endsWith(".json", true) -> "json"
    file.contentType.startsWith("text/") -> "text"
    else -> "unknown"
}

@Composable
fun FileGlyph(file: CloudFile, modifier: Modifier = Modifier) {
    val kind = remember(file.contentType, file.path) { fileKind(file) }
    if (LocalAppPreferences.current.artwork == ArtworkPack.Flat) {
        FlatFileGlyph(kind, file.name, modifier)
    } else if (LocalAppPreferences.current.artwork == ArtworkPack.Outline) {
        Icon(when (kind) {
            "pdf" -> CudIcons.PictureAsPdf; "image" -> CudIcons.Image; "video" -> CudIcons.PlayCircleOutline
            "sheet" -> CudIcons.TableChart; "zip" -> CudIcons.Inventory2; else -> CudIcons.Description
        }, null, modifier.padding(8.dp), tint = CudColors.Muted)
    } else {
        val pack = if (LocalAppPreferences.current.artwork == ArtworkPack.Frosted) "frost" else "glass"
        ArtworkImage(artwork("${pack}_file_$kind", artwork("glass_file_$kind")), modifier)
    }
}

/** One drawing node; no subcomposition or path/text allocation on each frame. */
@Composable
private fun FlatFileGlyph(kind: String, name: String, modifier: Modifier) {
    val color = fileTypeColor(kind)
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val label = remember(kind, name) { when (kind) {
        "pdf" -> "PDF"; "doc" -> "DOC"; "sheet" -> "XLS"; "slides" -> "PPT"; "zip" -> "ZIP"
        "code", "json" -> "{ }"; "text" -> "TXT"; "image" -> "IMG"; "video" -> "MP4"; "audio" -> "♪"
        else -> name.substringAfterLast('.', "FILE").take(4).uppercase()
    } }
    Box(modifier.drawWithCache {
        val body = Path().apply { moveTo(11f, 3f); lineTo(29f, 3f); lineTo(39f, 13f); lineTo(39f, 42f)
            quadraticTo(39f, 45f, 36f, 45f); lineTo(11f, 45f); quadraticTo(8f, 45f, 8f, 42f)
            lineTo(8f, 6f); quadraticTo(8f, 3f, 11f, 3f); close() }
        val fold = Path().apply { moveTo(29f, 3f); lineTo(29f, 10f); quadraticTo(29f, 13f, 32f, 13f); lineTo(39f, 13f); close() }
        val factor = minOf(size.width, size.height) / 48f
        val text = measurer.measure(label, TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium,
            fontSize = (size.width.toDp().value * .20f).sp, lineHeight = (size.width.toDp().value * .24f).sp, color = Color.White))
        val textAt = Offset((size.width - text.size.width) / 2f, (size.height - text.size.height) / 2f + size.width * .125f)
        onDrawBehind {
            scale(factor, factor, pivot = Offset.Zero) {
                drawPath(body, color)
                drawPath(fold, Color.White.copy(alpha = .34f))
            }
            drawText(text, topLeft = textAt)
        }
    })
}

/** WebP resources are decoded off the UI thread, at the displayed size. */
@Composable
private fun ArtworkImage(@DrawableRes resource: Int, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(context, resource) { ImageRequest.Builder(context).data(resource).crossfade(false).build() }
    AsyncImage(request, null, modifier, contentScale = ContentScale.Fit)
}

fun fileTypeColor(kind: String): Color = when (kind) {
    "pdf" -> Color(0xFFE36B70); "image" -> Color(0xFF43A78E); "video" -> Color(0xFF8B77CF)
    "audio" -> Color(0xFFCE7E9D); "sheet" -> Color(0xFF4CA786); "zip" -> Color(0xFFB59668)
    "slides" -> Color(0xFFE6A058); "code", "json" -> Color(0xFF728194); else -> Color(0xFF5D9DE6)
}

@Composable
fun Avatar(name: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(CircleShape).background(CudColors.Surface), contentAlignment = Alignment.Center) {
        Text(name.trim().firstOrNull()?.uppercase() ?: "C", color = CudColors.Ink, style = MaterialTheme.typography.titleMedium)
    }
}

/** Account picture from the provider, with the initial kept underneath while it loads. */
@Composable
fun UserAvatar(user: User?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val label = user?.name?.takeIf { it.isNotBlank() } ?: user?.email.orEmpty()
    Box(modifier.clip(CircleShape).background(CudColors.Blue.copy(alpha = .11f))
        .border(1.dp, CudColors.Blue.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
        Text(label.trim().firstOrNull()?.uppercase() ?: "C", color = CudColors.Blue, style = MaterialTheme.typography.titleLarge)
        user?.avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
            val request = remember(context, url) { ImageRequest.Builder(context).data(url).size(192).crossfade(false).memoryCacheKey("avatar:$url").build() }
            AsyncImage(
                request,
                contentDescription = "Фото профиля",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun StorageStrip(quota: StorageQuota, plan: String, modifier: Modifier = Modifier, color: Color? = null) {
    val tint = color ?: CudColors.Blue
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${formatBytes(quota.usedBytes)} из ${formatBytes(quota.allowanceBytes)}", style = MaterialTheme.typography.bodySmall,
                color = CudColors.Muted, modifier = Modifier.weight(1f))
            Text(plan, style = MaterialTheme.typography.labelMedium, color = CudColors.Muted)
        }
        Spacer(Modifier.height(8.dp))
        val target = if (quota.allowanceBytes > 0) (quota.usedBytes.toFloat() / quota.allowanceBytes).coerceIn(0f, 1f) else 0f
        val progress by animateFloatAsState(target, spring(stiffness = 230f), label = "storage")
        val motion = LocalMotionAllowed.current
        LinearProgressIndicator(progress = { if (motion) progress else target },
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape), color = tint,
            trackColor = CudColors.Surface, drawStopIndicator = {})
    }
}

@Composable
fun FolderCard(folder: CloudFolder, onClick: () -> Unit, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotionAllowed.current
    val scale by animateFloatAsState(if (pressed && motion) .97f else 1f, spring(stiffness = 500f), label = "folder.press")
    Column(modifier.width(126.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(RoundedCornerShape(12.dp)).clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 7.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            FolderGlyph(Modifier.size(76.dp, 62.dp), count = folder.files)
            if (onMore != null) IconButton(onClick = onMore, modifier = Modifier.size(36.dp)) { Icon(CudIcons.MoreHoriz, "Действия с папкой ${folder.name}", tint = CudColors.Muted, modifier = Modifier.size(17.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(fileCount(folder.files), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
    }
}

@Composable
fun FileRow(file: CloudFile, onClick: () -> Unit, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null,
    selected: Boolean = false, selectionMode: Boolean = false, onSelect: (() -> Unit)? = null, session: AuthSession? = null,
    thumbnails: Boolean = true) {
    val compact = LocalAppPreferences.current.density == FileDensity.Compact
    Row(modifier.fillMaxWidth().heightIn(min = if (compact) 62.dp else 72.dp)
        .clip(RoundedCornerShape(12.dp)).background(if (selected) CudColors.Blue.copy(alpha = .07f) else Color.Transparent)
        .combinedClickable(onClickLabel = if (selectionMode) "Выбрать файл" else "Открыть файл", onLongClickLabel = "Выбрать файл",
            onLongClick = onSelect ?: onMore, onClick = if (selectionMode && onSelect != null) onSelect else onClick)
        .padding(start = 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (selectionMode) Checkbox(selected, onCheckedChange = null)
            else if (thumbnails && file.isImage && LocalAppPreferences.current.thumbnails) SecurePhoto(file, session, Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)), thumbWidth = 128)
            else FileGlyph(file, Modifier.size(42.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(file.name, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (file.starredAt != null) Icon(CudIcons.Star, "В избранном", tint = CudColors.Muted, modifier = Modifier.size(13.dp))
            }
            val metadata = remember(file.sizeBytes, file.createdAt) { "${formatBytes(file.sizeBytes)}  ·  ${formatDate(file.createdAt)}" }
            Text(metadata, style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        }
        if (!selectionMode) IconButton(onClick = onMore ?: onClick, modifier = Modifier.size(48.dp)) {
            Icon(CudIcons.MoreHoriz, "Действия с файлом ${file.name}", tint = CudColors.Muted, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
fun FolderRow(folder: CloudFolder, onClick: () -> Unit, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null, enabled: Boolean = true) {
    Row(modifier.fillMaxWidth().heightIn(min = if (LocalAppPreferences.current.density == FileDensity.Compact) 62.dp else 72.dp)
        .clip(RoundedCornerShape(12.dp)).combinedClickable(enabled = enabled, onClick = onClick, onClickLabel = "Открыть папку", onLongClick = onMore)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FolderGlyph(Modifier.size(44.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (folder.files == 0) "Пустая папка" else fileCount(folder.files), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        }
        if (onMore != null) IconButton(onClick = onMore) { Icon(CudIcons.MoreHoriz, "Действия с папкой ${folder.name}", Modifier.size(19.dp), tint = CudColors.Muted) }
        else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(CudIcons.ChevronRight, null, Modifier.size(16.dp), tint = CudColors.Muted) }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, description: String, action: String? = null, onAction: () -> Unit = {}, modifier: Modifier = Modifier) {
    val kind = when (icon) {
        CudIcons.PhotoLibrary -> "gallery"; CudIcons.Link -> "share"; CudIcons.DeleteOutline -> "trash"
        CudIcons.StarOutline -> "star"; CudIcons.SearchOff -> "search"; else -> "folder"
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        StateIllustration(kind, Modifier.size(112.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(7.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium, color = CudColors.Muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            Button(onClick = onAction, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 13.dp)) { Text(action) }
        }
    }
}

@Composable
fun InlineError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = CudColors.Error.copy(alpha = .08f), shape = RoundedCornerShape(10.dp)) {
        Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(CudIcons.ErrorOutline, null, tint = CudColors.Error, modifier = Modifier.size(18.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(9.dp), color = CudColors.Error)
            TextButton(onClick = onRetry) { Text("Повторить", color = CudColors.Error) }
        }
    }
}

@Composable
fun ActionRow(icon: ImageVector, title: String, subtitle: String? = null, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        Icon(icon, null, tint = if (danger) CudColors.Error else CudColors.Muted, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) CudColors.Error else CudColors.Ink, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        }
        if (enabled && !danger) Icon(CudIcons.ChevronRight, null, tint = CudColors.Muted.copy(alpha = .6f), modifier = Modifier.size(15.dp))
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes Б"
    val units = listOf("КБ", "МБ", "ГБ", "ТБ", "ПБ")
    var value = bytes.toDouble(); var index = -1
    do { value /= 1024; index++ } while (value >= 1024 && index < units.lastIndex)
    return "${DecimalFormat(if (value >= 10 || value % 1.0 == 0.0) "0" else "0.#").format(value)} ${units[index]}"
}

fun fileCount(count: Int): String = "$count " + when {
    count % 100 in 11..14 -> "файлов"; count % 10 == 1 -> "файл"; count % 10 in 2..4 -> "файла"; else -> "файлов"
}

fun folderCount(count: Int): String = "$count " + when {
    count % 100 in 11..14 -> "папок"; count % 10 == 1 -> "папка"; count % 10 in 2..4 -> "папки"; else -> "папок"
}

private val fileDateFormat = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru"))

fun formatDate(iso: String): String = runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(fileDateFormat)
}.getOrDefault("—")
