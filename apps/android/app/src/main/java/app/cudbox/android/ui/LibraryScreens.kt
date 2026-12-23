package app.cudbox.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.cudbox.android.*
import app.cudbox.android.data.CloudFile
import app.cudbox.android.data.CloudLink
import app.cudbox.android.data.AuthSession
import app.cudbox.android.data.photoRequest
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class GalleryMode { Photos, Albums }
private data class GalleryAlbum(val key: String, val name: String, val files: List<CloudFile>, val video: Boolean = false)

/** Only the start/end of a gesture changes this value, never each scroll pixel. */
val LocalListScrolling = compositionLocalOf { false }

@Composable
fun PhotosScreen(state: AppState, actions: HomeActions) {
    var mode by rememberSaveable { mutableStateOf(GalleryMode.Photos) }
    var videoOnly by rememberSaveable { mutableStateOf(false) }
    var albumKey by rememberSaveable { mutableStateOf<String?>(null) }
    val media = remember(state.files, state.query, videoOnly) {
        state.files.filter { (it.isImage || it.isVideo) && (!videoOnly || it.isVideo) && it.path.contains(state.query, true) }
            .sortedByDescending { it.createdAt }
    }
    val albums = remember(state.files) { galleryAlbums(state.files) }
    val openAlbum = albums.firstOrNull { it.key == albumKey }
    val shown = openAlbum?.files ?: media
    val days = remember(shown) { galleryDays(shown) }
    val gridState = rememberLazyGridState()
    BackHandler(enabled = albumKey != null) { albumKey = null }
    Column(Modifier.fillMaxSize()) {
        if (openAlbum != null) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ albumKey = null }) { Icon(CudIcons.ArrowBack, "Назад к альбомам", Modifier.size(21.dp)) }
                Text(openAlbum.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(fileCount(openAlbum.files.size), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 20.dp, top = 2.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GalleryTab("Фото", mode == GalleryMode.Photos) { mode = GalleryMode.Photos }
                GalleryTab("Альбомы", mode == GalleryMode.Albums) { mode = GalleryMode.Albums }
                Spacer(Modifier.weight(1f))
                if (mode == GalleryMode.Photos) {
                    TextButton({ videoOnly = !videoOnly }) {
                        Text(if (videoOnly) "Только видео" else "Все", style = MaterialTheme.typography.bodySmall,
                            color = if (videoOnly) CudColors.Blue else CudColors.Muted)
                    }
                } else Text("${albums.size}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
            }
        }
        if (state.error != null) InlineError(state.error, actions.refresh, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        CompositionLocalProvider(LocalListScrolling provides gridState.isScrollInProgress) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val columns = if (maxWidth >= 600.dp) 5 else 3
            val selection = state.selected.isNotEmpty()
            when {
                state.loading && shown.isEmpty() -> LoadingPlaceholder()
                shown.isEmpty() && state.error == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(CudIcons.PhotoLibrary, if (state.query.isEmpty()) "Фото и видео пока нет" else "Ничего не найдено",
                        if (state.query.isEmpty()) "Загрузите фотографии с телефона или включите синхронизацию." else "Попробуйте другое название.",
                        action = if (state.account?.workspace?.can("file.write") == true && state.query.isEmpty()) "Добавить фотографии" else null, onAction = actions.add)
                }
                mode == GalleryMode.Albums && openAlbum == null -> LazyVerticalGrid(GridCells.Fixed(if (maxWidth >= 600.dp) 4 else 2),
                    modifier = Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp + BottomNavSpace),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    gridItems(albums, key = { it.key }, contentType = { "album" }) { album -> AlbumCard(album, state.session) { albumKey = album.key } }
                }
                else -> LazyVerticalGrid(GridCells.Fixed(columns), modifier = Modifier.fillMaxSize(), state = gridState,
                    contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 20.dp + BottomNavSpace),
                    horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    days.forEach { (date, files) ->
                        item(span = { GridItemSpan(maxLineSpan) }, key = "day:$date", contentType = "day") { GalleryDayHeader(date, files.size) }
                        gridItems(files, key = { it.id }, contentType = { "photo" }) { file ->
                            GalleryCell(file, state.session, file.id in state.selected, selection, actions)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun GalleryTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (selected) CudColors.Ink else Color.Transparent)
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) CudColors.Canvas else CudColors.Muted)
    }
}

@Composable
private fun GalleryDayHeader(date: LocalDate, count: Int) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 18.dp, top = 18.dp, bottom = 9.dp), verticalAlignment = Alignment.Bottom) {
        Text(galleryDayTitle(date), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text("$count", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
    }
}

@Composable
private fun GalleryCell(file: CloudFile, session: AuthSession?, selected: Boolean, selection: Boolean, actions: HomeActions) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(5.dp)
    Box(Modifier.aspectRatio(1f).clip(shape).background(CudColors.Surface)
        .combinedClickable(onClickLabel = "Открыть фото", onLongClickLabel = "Выбрать фото",
            onClick = { if (selection) actions.select(file) else actions.file(file) },
            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); actions.select(file) })) {
        SecurePhoto(file, session, Modifier.fillMaxSize())
        if (file.isVideo) Box(Modifier.align(Alignment.BottomStart).padding(6.dp).size(24.dp).background(Color.Black.copy(alpha = .46f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(CudIcons.PlayArrow, "Видео", tint = Color.White, modifier = Modifier.size(14.dp))
        }
        if (selected) {
            Box(Modifier.matchParentSize().background(CudColors.Blue.copy(alpha = .18f)).border(2.dp, CudColors.Blue, shape))
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(21.dp).background(CudColors.Blue, CircleShape), contentAlignment = Alignment.Center) {
                Icon(CudIcons.Check, "Выбрано", tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun AlbumCard(album: GalleryAlbum, session: AuthSession?, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.14f).clip(RoundedCornerShape(15.dp)).background(CudColors.Surface)) {
            val cover = album.files.firstOrNull()
            if (album.video || cover == null || !cover.isImage) {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A3D45), Color(0xFF1B1D22)))), contentAlignment = Alignment.Center) {
                    FileGlyph(cover ?: album.files.first(), Modifier.size(56.dp))
                    Box(Modifier.size(36.dp).background(Color.Black.copy(alpha = .34f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(CudIcons.PlayArrow, null, Modifier.size(18.dp), tint = Color.White)
                    }
                }
            } else SecurePhoto(cover, session, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha = .48f), RoundedCornerShape(9.dp)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                Text("${album.files.size}", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
        Text(album.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
        Text(fileCount(album.files.size), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
    }
}

private fun galleryDays(files: List<CloudFile>): List<Pair<LocalDate, List<CloudFile>>> =
    files.groupBy { file ->
        runCatching { Instant.parse(file.createdAt).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrDefault(LocalDate.MIN)
    }.entries.sortedByDescending { it.key }.map { it.key to it.value }

private fun galleryDayTitle(date: LocalDate): String = when (date) {
    LocalDate.now() -> "Сегодня"
    LocalDate.now().minusDays(1) -> "Вчера"
    LocalDate.MIN -> "Без даты"
    else -> date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")))
}

private fun galleryAlbums(files: List<CloudFile>): List<GalleryAlbum> {
    val media = files.filter { it.isImage || it.isVideo }
    val albums = media.filter { it.isImage }.groupBy { it.path.substringBeforeLast('/', "") }.map { (folder, items) ->
        val name = when {
            folder.isBlank() -> "Мой диск"
            folder.substringAfterLast('/').equals("camera", true) -> "Камера"
            else -> folder.substringAfterLast('/')
        }
        GalleryAlbum("folder:$folder", name, items.sortedByDescending { it.createdAt })
    }.sortedByDescending { it.files.size }
    val videos = media.filter { it.isVideo }.sortedByDescending { it.createdAt }
    return if (videos.isEmpty()) albums else albums + GalleryAlbum("videos", "Видео", videos, video = true)
}

@Composable
fun SecurePhoto(file: CloudFile, session: AuthSession?, modifier: Modifier = Modifier, fit: Boolean = false,
                thumbWidth: Int = 420) {
    val context = LocalContext.current
    val app = context.applicationContext as? CudBoxApplication
    if ((!LocalAppPreferences.current.thumbnails && !fit) || !file.isImage || file.sizeBytes > 20L * 1024 * 1024 || session == null || app == null) {
        Box(modifier.background(CudColors.Surface), contentAlignment = Alignment.Center) { FileGlyph(file, Modifier.size(42.dp)) }
        return
    }
    val scrolling = !fit && LocalListScrolling.current
    val request = remember(file, session, fit, thumbWidth, scrolling) {
        photoRequest(context, app.api, file, session, if (fit) 1600 else thumbWidth, thumbnail = !fit, scrolling = scrolling)
    }
    var loaded by remember(file.id, file.version, session.generation, session.workspaceId) { mutableStateOf(false) }
    Box(modifier.background(CudColors.Surface), contentAlignment = Alignment.Center) {
        if (!loaded) FileGlyph(file, Modifier.size(if (fit) 96.dp else 42.dp))
        AsyncImage(request, file.name, modifier = Modifier.fillMaxSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            onState = { loaded = it is AsyncImagePainter.State.Success })
    }
}

@Composable
fun LinksScreen(state: AppState, actions: HomeActions) {
    val filtered = state.links.filter { it.title.ifBlank { it.name }.contains(state.query, true) || it.path.contains(state.query, true) }
    Column(Modifier.fillMaxSize()) {
        Text("Доступ к файлам по ссылке", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        if (state.linksError != null) InlineError(state.linksError, actions.refresh, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        when {
            state.linksLoading -> LoadingPlaceholder()
            state.linksError == null && filtered.isEmpty() -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(CudIcons.Link, "Ссылок пока нет", "Откройте меню файла и нажмите «Поделиться». Созданные ссылки появятся здесь.")
            }
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp + BottomNavSpace)) {
                items(filtered, key = { it.id }) { link -> LinkRow(link, { actions.shareLink(link) }, { actions.revokeLink(link) }) }
            }
        }
    }
}

@Composable
private fun LinkRow(link: CloudLink, onShare: () -> Unit, onRevoke: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val available = link.active && !link.targetMissing
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(CudColors.Blue.copy(alpha = .08f)), contentAlignment = Alignment.Center) { Icon(CudIcons.Link, null, tint = CudColors.Blue, modifier = Modifier.size(23.dp)) }
        Column(Modifier.weight(1f)) {
            Text(link.title.ifBlank { link.name.ifBlank { link.path.substringAfterLast('/') } }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(when { link.targetMissing -> "Файл больше недоступен"; !link.active -> "Ссылка закрыта"; link.expiresAt != null -> "До ${formatDate(link.expiresAt)} · скачиваний: ${link.downloadCount}"; else -> "Без срока · скачиваний: ${link.downloadCount}" },
                color = CudColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(CudIcons.MoreHoriz, "Действия со ссылкой", tint = CudColors.Muted, modifier = Modifier.size(20.dp)) }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Поделиться") }, enabled = available, onClick = { menu = false; onShare() }, leadingIcon = { Icon(CudIcons.Share, null) })
                DropdownMenuItem(text = { Text("Закрыть доступ") }, enabled = available, onClick = { menu = false; onRevoke() }, leadingIcon = { Icon(CudIcons.LinkOff, null) })
            }
        }
    }
}

@Composable
fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CudColors.Panel)
        .border(1.dp, CudColors.Line.copy(alpha = .8f), RoundedCornerShape(20.dp)), content = content)
}

@Composable
fun ProfileScreen(state: AppState, actions: HomeActions) {
    val account = state.account
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 24.dp + BottomNavSpace), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            SettingsGroup {
                Row(Modifier.fillMaxWidth().clickable { actions.settings(SettingsPage.Account) }.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    UserAvatar(account?.user, Modifier.size(56.dp))
                    Column(Modifier.weight(1f)) {
                        Text(account?.user?.name?.takeIf { it.isNotBlank() } ?: "Ваш аккаунт", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(account?.user?.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        providerSummary(account?.user)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = CudColors.Blue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Icon(CudIcons.ChevronRight, null, Modifier.size(16.dp), tint = CudColors.Muted)
                }
                account?.usage?.storage?.let { quota ->
                    HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = CudColors.Line)
                    Column(Modifier.padding(18.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text("Ваше хранилище", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(account.plan.name, style = MaterialTheme.typography.bodySmall, color = CudColors.Blue)
                        }
                        Spacer(Modifier.height(12.dp)); StorageStrip(quota, "")
                    }
                }
            }
        }
        item { SettingsGroup {
            ActionRow(CudIcons.Workspaces, "Пространства", account?.workspace?.displayName()) { actions.settings(SettingsPage.Spaces) }
            ActionRow(CudIcons.Link, "Общие ссылки") { actions.tab(AppTab.Links) }
            if (account?.workspace?.can("trash.read") == true) ActionRow(CudIcons.DeleteOutline, "Корзина", onClick = actions.trash)
        } }
        item { SettingsGroup {
            ActionRow(CudIcons.Palette, "Оформление", "Тема, иконки и анимации") { actions.settings(SettingsPage.Appearance) }
            ActionRow(CudIcons.UploadFile, "Передачи") { actions.settings(SettingsPage.Transfers) }
            ActionRow(CudIcons.Lock, "Пароль и безопасность") { actions.settings(SettingsPage.Password) }
            if (account?.user?.emailVerifiedAt == null && account?.server?.mail == true) ActionRow(CudIcons.Mail, "Подтвердить почту", enabled = !state.busy, onClick = actions.verify)
        } }
        item { SettingsGroup { ActionRow(CudIcons.Logout, "Выйти из аккаунта", danger = true, onClick = actions.logout) } }
        item { Text("CudBox ${BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
    }
}

@Composable
fun TrashScreen(state: AppState, actions: HomeActions) {
    Column(Modifier.fillMaxSize()) {
        Text("Удалённые файлы можно восстановить", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        if (state.trashError != null) InlineError(state.trashError, actions.refresh, Modifier.padding(horizontal = 20.dp))
        when {
            state.trashLoading -> LoadingPlaceholder()
            state.trash.isEmpty() && state.trashError == null -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { EmptyState(CudIcons.DeleteOutline, "В корзине пусто", "Здесь будут файлы, которые вы удалите.") }
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 8.dp, bottom = 16.dp + BottomNavSpace)) {
                items(state.trash, key = { it.id }) { file ->
                    Row(Modifier.heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FileGlyph(file, Modifier.size(42.dp))
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatBytes(file.sizeBytes)} · ${formatDate(file.deletedAt.orEmpty())}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                        }
                        IconButton(onClick = { actions.restore(file) }, enabled = !state.busy && state.account?.workspace?.can("trash.restore") == true) { Icon(CudIcons.Restore, "Восстановить ${file.name}", tint = CudColors.Blue, modifier = Modifier.size(22.dp)) }
                    }
                }
            }
        }
    }
}
