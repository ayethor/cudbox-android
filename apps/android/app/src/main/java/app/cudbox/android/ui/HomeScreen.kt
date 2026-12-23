package app.cudbox.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import app.cudbox.android.*
import app.cudbox.android.data.*
import java.util.UUID

data class HomeActions(
    val tab: (AppTab) -> Unit = {}, val navigate: (String) -> Unit = {}, val query: (String) -> Unit = {},
    val filter: (FileFilter) -> Unit = {}, val sort: (FileSort) -> Unit = {}, val grid: () -> Unit = {}, val refresh: () -> Unit = {},
    val file: (CloudFile) -> Unit = {}, val more: (CloudFile) -> Unit = {}, val folderMore: (CloudFolder) -> Unit = {},
    val add: () -> Unit = {}, val workspaces: () -> Unit = {}, val trash: () -> Unit = {}, val closeTrash: () -> Unit = {},
    val restore: (CloudFile) -> Unit = {}, val profileName: () -> Unit = {}, val verify: () -> Unit = {}, val logout: () -> Unit = {},
    val shareLink: (CloudLink) -> Unit = {}, val revokeLink: (CloudLink) -> Unit = {}, val cancelTransfer: (UUID) -> Unit = {},
    val dismissTransfer: (UUID) -> Unit = {}, val incoming: () -> Unit = {}, val dismissIncoming: () -> Unit = {}, val legal: (String) -> Unit = {},
    val settings: (SettingsPage) -> Unit = {}, val closeSettings: () -> Unit = {}, val back: () -> Unit = {},
    val search: () -> Unit = {}, val closeSearch: () -> Unit = {}, val select: (CloudFile) -> Unit = {},
    val selectAll: (List<CloudFile>) -> Unit = {}, val clearSelection: () -> Unit = {},
    val copySelected: () -> Unit = {}, val moveSelected: () -> Unit = {}, val deleteSelected: () -> Unit = {},
)

val primaryTabs = listOf(AppTab.Overview, AppTab.Files, AppTab.Profile)

/** Room reserved under scrollable pages for the floating navigation pill. */
val BottomNavSpace = 100.dp

@Composable
fun HomeScreen(state: AppState, actions: HomeActions, modifier: Modifier = Modifier, settingsContent: @Composable () -> Unit = {}) {
    val savedScreens = rememberSaveableStateHolder()
    val selection = state.selected.isNotEmpty()
    val primary = when (state.tab) { AppTab.Photos, AppTab.Links -> AppTab.Overview; else -> state.tab }
    val pageKey = when { state.settings != null -> "settings"; state.showTrash -> "trash"; else -> state.tab.name }
    val grouped = state.settings != null || state.tab == AppTab.Profile || (state.tab == AppTab.Overview && !state.searchOpen)
    BoxWithConstraints(modifier.fillMaxSize().background(if (grouped) CudColors.Grouped else CudColors.Canvas)) {
        val wide = maxWidth >= 600.dp
        Row(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (wide && state.settings == null) Column(Modifier.width(96.dp).fillMaxHeight().background(CudColors.Panel).padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CloudLogo(Modifier.size(36.dp, 27.dp)); Spacer(Modifier.height(28.dp))
                primaryTabs.forEach { NavItem(it, primary == it, state.account?.user, { actions.tab(it) }, Modifier.fillMaxWidth().height(76.dp)) }
            }
            Column(Modifier.weight(1f)) {
                if (state.settings == null) MobileHeader(state, actions)
                Box(Modifier.fillMaxWidth().height(2.dp)) {
                    if (state.loading || state.busy) LinearProgressIndicator(Modifier.fillMaxSize(), color = CudColors.Blue, trackColor = Color.Transparent)
                }
                if (state.incoming.isNotEmpty()) Row(Modifier.fillMaxWidth().background(CudColors.Surface).padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Файлов для загрузки: ${state.incoming.size}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(actions.incoming, enabled = state.account != null && !state.busy) { Text("Загрузить") }
                    IconButton(actions.dismissIncoming) { Icon(CudIcons.Close, "Убрать входящие файлы", Modifier.size(20.dp)) }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    PageTransition(pageKey, Modifier.fillMaxSize()) { page ->
                        savedScreens.SaveableStateProvider(page) {
                            when (page) {
                                "settings" -> settingsContent()
                                "trash" -> TrashScreen(state, actions)
                                AppTab.Files.name -> FilesScreen(state, actions)
                                AppTab.Photos.name -> PhotosScreen(state, actions)
                                AppTab.Links.name -> LinksScreen(state, actions)
                                AppTab.Profile.name -> ProfileScreen(state, actions)
                                else -> OverviewScreen(state, actions, state.sync)
                            }
                        }
                    }
                    when {
                        selection -> SelectionBar(state, actions, Modifier.align(Alignment.BottomCenter))
                        !wide && state.settings == null -> {
                            // Fade the page into the floating pill so text never collides with its labels.
                             FloatingNavBar(state, actions, Modifier.align(Alignment.BottomCenter))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingNavBar(state: AppState, actions: HomeActions, modifier: Modifier = Modifier) {
    val primary = when (state.tab) { AppTab.Photos, AppTab.Links -> AppTab.Overview; else -> state.tab }
    val shape = RoundedCornerShape(26.dp)
    val glass = LocalAppPreferences.current.glassPanels
    Row(modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(72.dp)
        .shadow(if (glass) 6.dp else 3.dp, shape, ambientColor = Color.Black.copy(alpha = .08f), spotColor = Color.Black.copy(alpha = .10f))
        .clip(shape).background(CudColors.Panel.copy(alpha = if (glass) .94f else 1f))
        .border(1.dp, CudColors.Line.copy(alpha = .92f), shape).padding(horizontal = 6.dp, vertical = 6.dp)) {
        primaryTabs.forEach { tab -> NavPill(tab, primary == tab, state.account?.user, { actions.tab(tab) }, Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable
private fun NavPill(tab: AppTab, selected: Boolean, user: User?, onClick: () -> Unit, modifier: Modifier) {
    val target = if (selected) CudColors.Blue else CudColors.Muted
    val color = if (LocalMotionAllowed.current) animateColorAsState(target, label = "pill.color").value else target
    Column(modifier.clip(RoundedCornerShape(20.dp)).testTag("nav-${tab.name}")
        .background(if (selected) CudColors.Blue.copy(alpha = .11f) else Color.Transparent)
        .selectable(selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (tab == AppTab.Profile && user != null) {
            UserAvatar(user, Modifier.size(24.dp).then(if (selected) Modifier.border(1.5.dp, CudColors.Blue, CircleShape) else Modifier))
        } else Icon(when (tab) {
            AppTab.Overview -> if (selected) CudIcons.HomeFilled else CudIcons.Home
            AppTab.Files -> if (selected) CudIcons.FolderFilled else CudIcons.Folder
            else -> if (selected) CudIcons.PersonFilled else CudIcons.PersonOutline
        }, null, Modifier.size(22.dp), tint = color)
        Spacer(Modifier.height(3.dp))
        Text(tab.title, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun NavItem(tab: AppTab, selected: Boolean, user: User?, onClick: () -> Unit, modifier: Modifier) {
    val target = if (selected) CudColors.Blue else CudColors.Muted
    val color = if (LocalMotionAllowed.current) animateColorAsState(target, label = "tab.color").value else target
    Column(modifier.clip(RoundedCornerShape(16.dp)).testTag("nav-rail-${tab.name}").selectable(selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (tab == AppTab.Profile && user != null) {
            UserAvatar(user, Modifier.size(25.dp).then(if (selected) Modifier.border(1.5.dp, CudColors.Blue, CircleShape) else Modifier))
        } else Icon(when (tab) {
            AppTab.Overview -> if (selected) CudIcons.HomeFilled else CudIcons.Home
            AppTab.Files -> if (selected) CudIcons.FolderFilled else CudIcons.Folder
            else -> if (selected) CudIcons.PersonFilled else CudIcons.PersonOutline
        }, null, Modifier.size(23.dp), tint = color)
        Spacer(Modifier.height(5.dp))
        Text(tab.title, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun MobileHeader(state: AppState, actions: HomeActions) {
    var menu by remember { mutableStateOf(false) }
    val title = when {
        state.showTrash -> "Корзина"
        state.tab == AppTab.Files && state.filter != FileFilter.All -> state.filter.title
        state.tab == AppTab.Files && state.prefix.isNotEmpty() -> state.prefix.trimEnd('/').substringAfterLast('/')
        state.tab == AppTab.Overview -> "Обзор"
        else -> state.tab.title
    }
    val hasBack = state.showTrash || state.tab in setOf(AppTab.Photos, AppTab.Links) || (state.tab == AppTab.Files && (state.prefix.isNotEmpty() || state.filter != FileFilter.All))
    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(start = if (hasBack || state.searchOpen || state.selected.isNotEmpty()) 8.dp else 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            state.selected.isNotEmpty() -> {
                IconButton(actions.clearSelection) { Icon(CudIcons.Close, "Отменить выбор") }
                Text("Выбрано: ${state.selected.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { actions.selectAll(visibleFiles(state)) }) { Icon(CudIcons.SelectAll, "Выбрать все файлы", Modifier.size(23.dp)) }
            }
            state.searchOpen -> {
                IconButton(actions.closeSearch) { Icon(CudIcons.ArrowBack, "Закрыть поиск", Modifier.size(23.dp)) }
                SearchField(state.query, actions.query, if (state.tab == AppTab.Links) "Найти ссылку" else "Найти файл", Modifier.weight(1f), focus = true)
            }
            else -> {
                if (hasBack) IconButton(actions.back) { Icon(CudIcons.ArrowBack, "Назад", Modifier.size(23.dp)) }
                if (state.tab == AppTab.Overview && !hasBack) { CloudLogo(Modifier.size(30.dp, 24.dp)); Spacer(Modifier.width(9.dp)) }
                Text(title, Modifier.weight(1f), style = if (hasBack) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.tab != AppTab.Profile && !state.showTrash) IconButton(actions.search) { Icon(CudIcons.Search, "Поиск", Modifier.size(23.dp)) }
                if (!state.showTrash && state.tab in setOf(AppTab.Overview, AppTab.Files, AppTab.Photos) && state.account?.workspace?.can("file.write") == true) {
                    IconButton(actions.add, modifier = Modifier.semantics { contentDescription = "Добавить файлы или папку" }) {
                        Box(Modifier.size(34.dp).background(CudColors.Blue, CircleShape), contentAlignment = Alignment.Center) { Icon(CudIcons.Add, null, Modifier.size(21.dp), tint = Color.White) }
                    }
                }
                if (state.tab == AppTab.Profile) IconButton(onClick = { actions.settings(SettingsPage.Main) }) { Icon(CudIcons.Settings, "Настройки", Modifier.size(23.dp)) }
                else Box {
                    IconButton(onClick = { menu = true }) { Icon(CudIcons.MoreHoriz, "Ещё", Modifier.size(21.dp)) }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Обновить") }, leadingIcon = { Icon(CudIcons.Refresh, null) }, onClick = { menu = false; actions.refresh() })
                        DropdownMenuItem(text = { Text("Пространства") }, leadingIcon = { Icon(CudIcons.Workspaces, null) }, onClick = { menu = false; actions.workspaces() })
                        DropdownMenuItem(text = { Text("Настройки") }, leadingIcon = { Icon(CudIcons.Settings, null) }, onClick = { menu = false; actions.settings(SettingsPage.Main) })
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewScreen(state: AppState, actions: HomeActions, sync: SyncSettings) {
    if (state.searchOpen) { FilesScreen(state.copy(filter = FileFilter.All, prefix = ""), actions); return }
    val recent = remember(state.files) { state.files.filterNot { it.isMarker }.sortedByDescending { it.createdAt }.take(12) }
    val listState = rememberLazyListState()
    CompositionLocalProvider(LocalListScrolling provides listState.isScrollInProgress) {
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 20.dp + BottomNavSpace)) {
        item(key = "overview", contentType = "overview") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SpaceCard(state, actions)
                Spacer(Modifier.height(12.dp))
                CategoryGrid(state, actions)
                Spacer(Modifier.height(12.dp))
                OverviewShortcuts(sync, actions)
                StatusNote(state, actions)
                Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Недавние", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { actions.tab(AppTab.Files) }) { Text("Все файлы") }
                }
            }
        }
        when {
            state.loading && recent.isEmpty() -> item { LoadingPlaceholder() }
            recent.isEmpty() && state.error == null -> item {
                Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(OverviewCardShape).background(CudColors.Panel).padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(CudIcons.CloudUpload, null, Modifier.size(28.dp), tint = CudColors.Muted)
                    Text("Загрузите первый файл", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                    Text("Документы и фотографии будут здесь", color = CudColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            else -> itemsIndexed(recent, key = { _, file -> file.id }, contentType = { _, _ -> "file" }) { index, file ->
                val shape = when {
                    recent.size == 1 -> OverviewCardShape
                    index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                    index == recent.lastIndex -> RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Column(Modifier.padding(horizontal = 16.dp).clip(shape).background(CudColors.Panel)) {
                    FileRow(file, { actions.file(file) }, Modifier.padding(start = 8.dp, end = 4.dp),
                        onMore = { actions.more(file) }, onSelect = { actions.select(file) },
                        selected = file.id in state.selected, selectionMode = state.selected.isNotEmpty(), session = state.session)
                    if (index != recent.lastIndex) HorizontalDivider(Modifier.padding(start = 64.dp, end = 12.dp), color = CudColors.Line)
                }
            }
        }
    }
    }
}

private val OverviewCardShape = RoundedCornerShape(20.dp)

@Composable
private fun SpaceCard(state: AppState, actions: HomeActions) {
    val account = state.account
    val quota = account?.usage?.storage
    val target = if (quota != null && quota.allowanceBytes > 0) (quota.usedBytes.toFloat() / quota.allowanceBytes).coerceIn(0f, 1f) else 0f
    val progress = animateFloatAsState(target, spring(stiffness = 220f), label = "overview.storage")
    val motion = LocalMotionAllowed.current
    Column(Modifier.fillMaxWidth().clip(OverviewCardShape).background(CudColors.Panel)
        .clickable(onClick = actions.workspaces).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(CudColors.Grouped), contentAlignment = Alignment.Center) {
                Icon(CudIcons.CloudQueue, null, Modifier.size(24.dp), tint = CudColors.Ink)
            }
            Column(Modifier.weight(1f)) {
                Text(account?.workspace?.displayName() ?: "Пространство", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (quota != null) "${formatBytes(quota.usedBytes)} из ${formatBytes(quota.allowanceBytes)}" else "Выберите пространство",
                    style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
            }
            Icon(CudIcons.KeyboardArrowDown, "Выбрать пространство", Modifier.size(18.dp), tint = CudColors.Ink.copy(alpha = .5f))
        }
        if (quota != null) {
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(progress = { if (motion) progress.value else target },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = CudColors.Blue,
                trackColor = CudColors.Grouped, drawStopIndicator = {})
        }
    }
}

@Composable
private fun OverviewShortcuts(sync: SyncSettings, actions: HomeActions) {
    Column(Modifier.fillMaxWidth().clip(OverviewCardShape).background(CudColors.Panel)) {
        OverviewAction(CudIcons.Sync, "Синхронизация", syncStatusText(sync),
            if (sync.lastError != null) CudColors.Error else CudColors.Muted) { actions.settings(SettingsPage.Sync) }
        HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp), color = CudColors.Line)
        OverviewAction(CudIcons.Link, "Общие ссылки", null) { actions.tab(AppTab.Links) }
        HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp), color = CudColors.Line)
        OverviewAction(CudIcons.DeleteOutline, "Корзина", null) { actions.trash() }
    }
}

@Composable
private fun OverviewAction(icon: ImageVector, title: String, subtitle: String?, subtitleColor: Color = CudColors.Muted, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = CudColors.Ink)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Icon(CudIcons.ChevronRight, null, Modifier.size(16.dp), tint = CudColors.Muted.copy(alpha = .7f))
    }
}

@Composable
private fun CategoryGrid(state: AppState, actions: HomeActions) {
    val categories = listOf(FileFilter.Documents, FileFilter.Images, FileFilter.Videos, FileFilter.Audio, FileFilter.Archives, FileFilter.Starred)
    val counts = remember(state.files) { FileFilter.entries.associateWith { filter -> state.files.count { it.matches(filter) } } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        categories.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { category ->
                    val count = counts[category] ?: 0
                    val icon = when (category) {
                        FileFilter.Images -> CudIcons.PhotoLibrary
                        FileFilter.Videos -> CudIcons.PlayArrow
                        FileFilter.Documents -> CudIcons.Description
                        FileFilter.Audio -> CudIcons.MusicNote
                        FileFilter.Archives -> CudIcons.Inventory2
                        else -> CudIcons.Star
                    }
                    val color = when (category) {
                        FileFilter.Documents -> Color(0xFFF5B301)
                        FileFilter.Images -> Color(0xFF7C6CF6)
                        FileFilter.Videos -> Color(0xFF5B8DEF)
                        FileFilter.Audio -> Color(0xFFF04452)
                        FileFilter.Archives -> Color(0xFF2FA8A0)
                        else -> Color(0xFF22B573)
                    }
                    CategoryCard(category, count, icon, color) {
                        if (category == FileFilter.Images) actions.tab(AppTab.Photos) else actions.filter(category)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RowScope.CategoryCard(category: FileFilter, count: Int, icon: ImageVector, color: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotionAllowed.current
    val scale by animateFloatAsState(if (pressed && motion) .97f else 1f, spring(stiffness = 520f), label = "category.press")
    Row(Modifier.weight(1f).heightIn(min = 64.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(RoundedCornerShape(18.dp)).background(CudColors.Panel)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Color.White)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(category.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(fileCount(count), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, maxLines = 1)
        }
    }
}

fun visibleFiles(state: AppState): List<CloudFile> {
    val disk = state.account?.disk?.slug ?: "disk"
    val raw = state.files.filter { it.matches(state.filter) && (state.query.isBlank() || it.displayPath(disk).contains(state.query.trim(), true)) }
    return if (state.tab == AppTab.Overview && !state.searchOpen) raw.sortedByDescending { it.createdAt }.take(12)
        else if (state.query.isNotBlank() || state.filter != FileFilter.All || state.tab == AppTab.Overview) raw
        else directoryLevel(raw, disk, state.prefix).files
}

@Composable
private fun FilesScreen(state: AppState, actions: HomeActions) {
    val disk = state.account?.disk?.slug ?: "disk"
    val flat = state.query.isNotBlank() || state.filter != FileFilter.All || state.tab == AppTab.Overview
    val level = remember(state.files, state.prefix, state.filter, state.query, disk, flat) {
        if (flat) DirectoryLevel(emptyList(), visibleFiles(state)) else directoryLevel(state.files, disk, state.prefix)
    }
    val sorted = remember(level.files, state.sort) { sortFiles(level.files, state.sort) }
    val canWrite = state.account?.workspace?.can("file.write") == true
    val writableFolders = remember(level.folders, state.files, disk, canWrite) {
        if (!canWrite) emptySet() else {
            val locations = UploadLocationIndex(state.files, disk)
            level.folders.filter { locations.resolve(it.prefix).project == disk }.mapTo(hashSetOf()) { it.prefix }
        }
    }
    val listState = rememberSaveable(state.prefix, state.filter, state.query, saver = LazyListState.Saver) { LazyListState() }
    val haptic = LocalHapticFeedback.current
    val selectionMode = state.selected.isNotEmpty()
    Column(Modifier.fillMaxSize()) {
        if (state.query.isBlank() && state.filter == FileFilter.All && state.tab == AppTab.Files) Breadcrumbs(state, actions)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (flat) fileCount(sorted.size) else "${folderCount(level.folders.size)} · ${fileCount(sorted.size)}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, modifier = Modifier.weight(1f))
            SortControl(state.sort, actions.sort)
            IconButton(actions.grid) { Icon(if (state.grid) CudIcons.ViewList else CudIcons.GridView,
                if (state.grid) "Показать списком" else "Показать сеткой", Modifier.size(21.dp), tint = CudColors.Muted) }
        }
        StatusNote(state, actions)
        when {
            state.loading && state.files.isEmpty() -> LoadingPlaceholder()
            sorted.isEmpty() && level.folders.isEmpty() && state.error == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState(when { state.query.isNotBlank() -> CudIcons.SearchOff; state.filter == FileFilter.Starred -> CudIcons.StarOutline; else -> CudIcons.FolderOpen },
                    if (state.query.isNotBlank()) "Ничего не найдено" else if (state.filter == FileFilter.Starred) "Нет избранных файлов" else "Папка пуста",
                    if (state.query.isNotBlank()) "Проверьте название или попробуйте другое." else if (state.filter == FileFilter.Starred) "Добавляйте важные файлы в избранное через меню." else "Добавьте файлы с телефона или создайте папку.",
                    action = if (!flat && state.account?.workspace?.can("file.write") == true) "Загрузить файлы" else null, onAction = actions.add)
            }
            state.grid -> FileGrid(level.folders, sorted, writableFolders, state, actions, Modifier.weight(1f))
            else -> { CompositionLocalProvider(LocalListScrolling provides listState.isScrollInProgress) {
              LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("file-list"), state = listState, contentPadding = PaddingValues(start = 20.dp, end = 8.dp, bottom = 16.dp + BottomNavSpace)) {
                items(level.folders, key = { "folder:${it.prefix}" }, contentType = { "folder" }) { folder ->
                    val writable = folder.prefix in writableFolders
                    FolderRow(folder, { actions.navigate(folder.prefix) }, onMore = if (writable && !selectionMode) { { actions.folderMore(folder) } } else null, enabled = !selectionMode)
                }
                items(sorted, key = { it.id }, contentType = { if (it.isImage) "photo-row" else "file-row" }) { file ->
                    FileRow(file, { actions.file(file) }, onMore = { actions.more(file) }, selected = file.id in state.selected, selectionMode = selectionMode,
                        onSelect = { if (!selectionMode) haptic.performHapticFeedback(HapticFeedbackType.LongPress); actions.select(file) }, session = state.session)
                }
              }
            } }
        }
    }
}

@Composable
private fun Breadcrumbs(state: AppState, actions: HomeActions) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(actions.workspaces, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(state.account?.workspace?.displayName() ?: "Мой диск", color = CudColors.Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(5.dp)); Icon(CudIcons.KeyboardArrowDown, null, Modifier.size(13.dp), tint = CudColors.Muted)
        }
        if (state.prefix.isNotEmpty()) {
            Icon(CudIcons.ChevronRight, null, Modifier.size(12.dp), tint = CudColors.Muted)
            TextButton({ actions.navigate("") }, contentPadding = PaddingValues(horizontal = 7.dp)) { Text("Мой диск", style = MaterialTheme.typography.bodySmall) }
            val parts = state.prefix.trimEnd('/').split('/')
            parts.forEachIndexed { index, part ->
                Icon(CudIcons.ChevronRight, null, Modifier.size(12.dp), tint = CudColors.Muted)
                TextButton({ actions.navigate(parts.take(index + 1).joinToString("/", postfix = "/")) }, contentPadding = PaddingValues(horizontal = 7.dp)) {
                    Text(part, style = MaterialTheme.typography.bodySmall, color = if (index == parts.lastIndex) CudColors.Ink else CudColors.Muted)
                }
            }
        }
    }
}

@Composable
private fun FileGrid(folders: List<CloudFolder>, files: List<CloudFile>, writableFolders: Set<String>, state: AppState, actions: HomeActions, modifier: Modifier) {
    val gridState = rememberLazyGridState()
    CompositionLocalProvider(LocalListScrolling provides gridState.isScrollInProgress) {
    LazyVerticalGrid(GridCells.Adaptive(108.dp), modifier.padding(horizontal = 12.dp), state = gridState, contentPadding = PaddingValues(bottom = 16.dp + BottomNavSpace), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        gridItems(folders, key = { "folder:${it.prefix}" }, contentType = { "folder" }) { folder ->
            val writable = folder.prefix in writableFolders
            Column(Modifier.clip(RoundedCornerShape(14.dp)).combinedClickable(enabled = state.selected.isEmpty(), onClick = { actions.navigate(folder.prefix) },
                onLongClick = if (writable) { { actions.folderMore(folder) } } else null).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FolderGlyph(Modifier.size(60.dp)); Text(folder.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                Text(fileCount(folder.files), color = CudColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        gridItems(files, key = { it.id }, contentType = { if (it.isImage) "photo" else "file" }) { file ->
            FileTile(file, state.session, file.id in state.selected, state.selected.isNotEmpty(), actions)
        }
    }
    }
}

@Composable
private fun FileTile(file: CloudFile, session: AuthSession?, selected: Boolean, selectionMode: Boolean, actions: HomeActions) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(if (selected) CudColors.Blue.copy(alpha = .08f) else Color.Transparent)
        .combinedClickable(onClick = { if (!selectionMode) actions.file(file) else actions.select(file) }, onLongClick = { actions.select(file) }).padding(10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.2f).clip(RoundedCornerShape(12.dp))
            .background(if (file.isImage) CudColors.Surface else Color.Transparent), contentAlignment = Alignment.Center) {
            if (file.isImage) SecurePhoto(file, session, Modifier.fillMaxSize()) else FileGlyph(file, Modifier.size(54.dp))
            if (selectionMode) Checkbox(selected, null, modifier = Modifier.align(Alignment.TopEnd))
        }
        Text(file.name, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(formatBytes(file.sizeBytes), Modifier.weight(1f), color = CudColors.Muted, style = MaterialTheme.typography.bodySmall)
            if (!selectionMode) IconButton({ actions.more(file) }, modifier = Modifier.size(48.dp)) { Icon(CudIcons.MoreHoriz, "Действия с файлом ${file.name}", Modifier.size(18.dp)) }
            else Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun SelectionBar(state: AppState, actions: HomeActions, modifier: Modifier = Modifier) {
    val selected = state.files.filter { it.id in state.selected }
    val canMove = selected.all { it.projectSlug == state.account?.disk?.slug } && state.account?.workspace?.can("file.write") == true
    val shape = RoundedCornerShape(26.dp)
    Row(modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth()
        .shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = .08f), spotColor = Color.Black.copy(alpha = .10f))
        .clip(shape).background(CudColors.Panel).border(1.dp, CudColors.Line, shape)
        .heightIn(min = 70.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        SelectionAction(CudIcons.Copy, "Копировать", canMove && !state.busy, actions.copySelected, Modifier.weight(1f))
        SelectionAction(CudIcons.Move, "Перенести", canMove && !state.busy, actions.moveSelected, Modifier.weight(1f))
        SelectionAction(CudIcons.DeleteOutline, "Удалить", state.account?.workspace?.can("file.delete") == true && !state.busy, actions.deleteSelected, Modifier.weight(1f), danger = true)
    }
}

@Composable
private fun SelectionAction(icon: ImageVector, title: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier, danger: Boolean = false) {
    Column(modifier.heightIn(min = 66.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val color = (if (danger) CudColors.Error else CudColors.Ink).copy(alpha = if (enabled) 1f else .3f)
        Icon(icon, null, Modifier.size(22.dp), tint = color); Spacer(Modifier.height(5.dp)); Text(title, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun StatusNote(state: AppState, actions: HomeActions) {
    if (state.offline) Text("Сохранённая копия · ${formatDate(state.savedAt.orEmpty())}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    state.error?.let { InlineError(it, actions.refresh, Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
    val active = state.transfers.count { !it.state.isFinished }
    if (active > 0) Row(Modifier.fillMaxWidth().clickable { actions.settings(SettingsPage.Transfers) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
        Text("Передаётся файлов: $active", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = CudColors.Blue)
        Icon(CudIcons.ChevronRight, null, Modifier.size(15.dp), tint = CudColors.Muted)
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, focus: Boolean = false) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(focus) { if (focus) requester.requestFocus() }
    Row(modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(14.dp)).background(CudColors.Surface).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(CudIcons.Search, null, Modifier.size(19.dp), tint = CudColors.Muted); Spacer(Modifier.width(10.dp))
        BasicTextField(value, onChange, Modifier.weight(1f).focusRequester(requester).semantics { contentDescription = placeholder }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = CudColors.Ink), cursorBrush = SolidColor(CudColors.Blue),
            decorationBox = { input -> Box { if (value.isEmpty()) Text(placeholder, color = CudColors.Muted, style = MaterialTheme.typography.bodyMedium); input() } })
        if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(CudIcons.Close, "Очистить поиск", Modifier.size(18.dp)) }
        else Spacer(Modifier.width(10.dp))
    }
}

@Composable
private fun SortControl(selected: FileSort, onSelect: (FileSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton({ expanded = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(when (selected) { FileSort.Recent -> "По дате"; FileSort.Name -> "По имени"; FileSort.Size -> "По размеру" }, style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
            Spacer(Modifier.width(4.dp)); Icon(CudIcons.KeyboardArrowDown, "Сортировка", Modifier.size(13.dp), tint = CudColors.Muted)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            FileSort.entries.forEach { sort -> DropdownMenuItem(text = { Text(sort.title) }, onClick = { expanded = false; onSelect(sort) }, trailingIcon = if (sort == selected) { { Icon(CudIcons.Check, null, tint = CudColors.Blue) } } else null) }
        }
    }
}

@Composable
fun SectionTitle(title: String, count: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall); if (count != null) Text(count, color = CudColors.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun LoadingPlaceholder() {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        repeat(4) { Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ShimmerBox(Modifier.size(44.dp), RoundedCornerShape(11.dp))
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                ShimmerBox(Modifier.height(12.dp).width(150.dp), CircleShape)
                ShimmerBox(Modifier.height(9.dp).width(90.dp), CircleShape)
            }
        } }
    }
}

@Composable
fun TransferPanel(transfers: List<TransferItem>, actions: HomeActions, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(CudColors.Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        transfers.forEach { transfer -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(if (transfer.state == WorkInfo.State.SUCCEEDED) CudIcons.CheckCircleOutline else CudIcons.UploadFile, null, Modifier.size(23.dp), tint = CudColors.Blue)
            Column(Modifier.weight(1f)) {
                Text(transfer.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(when (transfer.state) { WorkInfo.State.SUCCEEDED -> "Готово"; WorkInfo.State.FAILED -> transfer.error ?: "Ошибка передачи"; WorkInfo.State.CANCELLED -> "Отменено"; WorkInfo.State.RUNNING -> "Передача · ${transfer.progress.coerceAtLeast(0)}%"; else -> "Ожидает подключения" }, style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                val target = transfer.progress.coerceAtLeast(0) / 100f; val animated by animateFloatAsState(target, label = "transfer.progress"); val motion = LocalMotionAllowed.current
                if (transfer.state == WorkInfo.State.RUNNING) LinearProgressIndicator(progress = { if (motion) animated else target }, modifier = Modifier.fillMaxWidth().padding(top = 5.dp).height(3.dp), color = CudColors.Blue, trackColor = CudColors.Line, drawStopIndicator = {})
            }
            IconButton({ if (transfer.state.isFinished) actions.dismissTransfer(transfer.id) else actions.cancelTransfer(transfer.id) }) { Icon(CudIcons.Close, if (transfer.state.isFinished) "Скрыть передачу" else "Отменить передачу", Modifier.size(20.dp)) }
        } }
    }
}

fun Workspace.displayName(): String = if (kind == "personal") "Личное пространство" else name
fun AppTab.icon(): ImageVector = when (this) { AppTab.Overview -> CudIcons.Home; AppTab.Files -> CudIcons.Folder; AppTab.Photos -> CudIcons.PhotoLibrary; AppTab.Links -> CudIcons.Link; AppTab.Profile -> CudIcons.PersonOutline }
fun parentPrefix(prefix: String): String = prefix.trimEnd('/').substringBeforeLast('/', "").let { if (it.isBlank()) "" else "$it/" }
fun sortFiles(files: List<CloudFile>, sort: FileSort): List<CloudFile> = when (sort) { FileSort.Recent -> files.sortedByDescending { it.createdAt }; FileSort.Name -> files.sortedBy { it.name.lowercase() }; FileSort.Size -> files.sortedByDescending { it.sizeBytes } }
