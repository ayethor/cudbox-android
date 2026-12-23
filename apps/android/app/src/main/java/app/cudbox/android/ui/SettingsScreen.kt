package app.cudbox.android.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.cudbox.android.R
import app.cudbox.android.*
import app.cudbox.android.data.*
import coil.imageLoader
import java.math.BigDecimal

@Composable
fun SettingsScreen(state: AppState, preferences: AppPreferences, model: AppViewModel, actions: HomeActions) {
    val currentPage = state.settings ?: SettingsPage.Main
    var spaceDialog by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf(false) }
    var memberMenu by remember { mutableStateOf<SpaceMember?>(null) }
    var remove by remember { mutableStateOf<SpaceMember?>(null) }
    var ownership by remember { mutableStateOf<SpaceMember?>(null) }
    var allocation by remember { mutableStateOf<StorageAllocation?>(null) }
    val workspace = state.account?.workspace

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = model::closeSettings) { Icon(CudIcons.ArrowBack, "Назад из настроек", Modifier.size(21.dp)) }
            Text(currentPage.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        }
        if (state.settingsLoading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = CudColors.Blue, trackColor = CudColors.Surface)
        state.settingsError?.let { InlineError(it, model::loadSettings, Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
        PageTransition(currentPage.name, Modifier.weight(1f)) { page ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                when (SettingsPage.valueOf(page)) {
                    SettingsPage.Main -> item {
                        SettingsMainPage(
                            user = state.account?.user,
                            workspace = workspace,
                            preferences = preferences,
                            sync = state.sync,
                            canReadTrash = workspace?.can("trash.read") == true,
                            onProfile = { model.openSettings(SettingsPage.Account) },
                            onOpen = model::openSettings,
                            onLinks = { actions.tab(AppTab.Links) },
                            onTrash = { model.closeSettings(); actions.trash() },
                            onLegal = actions.legal,
                        )
                    }
                    SettingsPage.Account -> item {
                        AccountSettingsPage(
                            state = state,
                            onRename = actions.profileName,
                            onVerify = model::verifyEmail,
                            onPassword = { model.openSettings(SettingsPage.Password) },
                            onStorage = { model.openSettings(SettingsPage.Storage) },
                            onSpaces = { model.openSettings(SettingsPage.Spaces) },
                            onLink = model::linkProvider,
                            onUnlink = model::unlinkProvider,
                            onLogout = actions.logout,
                        )
                    }
                    SettingsPage.Appearance -> item { AppearanceSettings(preferences, model::updatePreferences) }
                    SettingsPage.Cache -> item { CacheSettingsPage() }
                    SettingsPage.About -> item { AboutSettingsPage(actions) }
                    SettingsPage.Sync -> item {
                        SyncSettingsPage(state.sync, SyncActions(
                            setEnabled = model::setSyncEnabled,
                            setPhotos = model::setPhotoSync,
                            photosDenied = model::photoPermissionDenied,
                            addFolder = model::addSyncFolder,
                            removeFolder = model::removeSyncFolder,
                            setFolderEnabled = model::setSyncFolderEnabled,
                            setWifiOnly = { value -> model.updateSync { it.copy(wifiOnly = value) } },
                            syncNow = model::syncNow,
                        ))
                    }
                    SettingsPage.Transfers -> item {
                        ToggleRow("Только безлимитная сеть", "Новые передачи ждут Wi-Fi или другую сеть без лимита", preferences.wifiOnly) { value -> model.updatePreferences { it.copy(wifiOnly = value) } }
                        SettingsCaption("ТЕКУЩИЕ ПЕРЕДАЧИ")
                        if (state.transfers.isEmpty()) Text("Очередь пуста", Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium, color = CudColors.Muted)
                        else TransferPanel(state.transfers, actions, Modifier.padding(horizontal = 24.dp))
                    }
                    SettingsPage.Spaces -> {
                        val spaces = state.spaces.ifEmpty { state.account?.workspaces.orEmpty() }
                        item { SpacesIntro(spaces.size, state.busy, onCreate = { spaceDialog = "create" }, onJoin = { spaceDialog = "join" }) }
                        if (spaces.isEmpty()) item { EmptySpacesCard() }
                        else items(spaces, key = { it.id }) { space ->
                            SpaceOverviewCard(
                                space = space,
                                current = space.id == workspace?.id,
                                busy = state.busy,
                                canMembers = workspace?.can("member.read") == true,
                                canSettings = workspace?.can("space.settings") == true,
                                onOpen = { model.switchWorkspace(space) },
                                onMembers = { model.openSettings(SettingsPage.Members) },
                                onSettings = { model.openSettings(SettingsPage.Space) },
                            )
                        }
                    }
                    SettingsPage.Space -> item {
                        SpaceSettingsPage(
                            workspace = workspace,
                            access = state.spaceAccess,
                            memberCount = state.members?.members?.size,
                            busy = state.busy,
                            onEdit = { spaceDialog = "edit" },
                            onMembers = { model.openSettings(SettingsPage.Members) },
                            onStorage = { model.openSettings(SettingsPage.Storage) },
                            onToggleAccess = model::setSpaceAccess,
                            onShareInvite = { code ->
                                actions.shareLink(CloudLink("invitation", url = "https://my-cudbox.cv/join?code=$code",
                                    title = "Приглашение в ${workspace?.name.orEmpty()}"))
                            },
                        )
                    }
                    SettingsPage.Members -> {
                        item {
                            MembersHeader(workspace, state.members?.members?.size, state.busy,
                                canInvite = workspace?.can("member.invite") == true,
                                onInvite = { invite = true })
                        }
                        items(state.members?.members.orEmpty(), key = { it.userId }) { member ->
                            val isYou = member.userId == state.account?.user?.id
                            val canManage = workspace?.can("member.manage") == true && roleRank(workspace.role) > roleRank(member.role)
                            val canTransfer = workspace?.can("space.transfer") == true
                            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                UserAvatar(User(member.userId, member.email.orEmpty(), member.name, member.avatarUrl), Modifier.size(44.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text(member.name?.takeIf { it.isNotBlank() } ?: member.email ?: "Участник",
                                            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (isYou) MiniChip("Вы", CudColors.Blue)
                                    }
                                    Text(member.email ?: "Почта скрыта", style = MaterialTheme.typography.bodySmall,
                                        color = CudColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MiniChip(roleLabel(member.role), CudColors.Muted)
                                        member.joinedAt?.takeIf { it.isNotBlank() }?.let {
                                            Text("с ${formatDate(it)}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                                        }
                                    }
                                }
                                if (!isYou && workspace?.kind != "personal" && (canManage || canTransfer)) {
                                    Box {
                                        IconButton(onClick = { memberMenu = member }) { Icon(CudIcons.MoreHoriz, "Действия с участником", tint = CudColors.Muted) }
                                        DropdownMenu(memberMenu?.userId == member.userId, onDismissRequest = { memberMenu = null }) {
                                            if (canManage) listOf("viewer", "editor", "admin").filter { roleRank(it) < roleRank(workspace?.role.orEmpty()) }.forEach { role ->
                                                DropdownMenuItem(text = { Text(roleLabel(role)) }, onClick = { memberMenu = null; model.changeMember(member, role) })
                                            }
                                            if (canTransfer) DropdownMenuItem(text = { Text("Передать пространство") }, onClick = { memberMenu = null; ownership = member })
                                            if (canManage) DropdownMenuItem(text = { Text("Удалить", color = CudColors.Error) }, onClick = { memberMenu = null; remove = member })
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(start = 76.dp, end = 20.dp), color = CudColors.Line)
                        }
                    }
                    SettingsPage.Storage -> {
                        item { StorageSummary(state.storageBag) { model.openSettings(SettingsPage.Spaces) } }
                        items(state.storageBag?.spaces.orEmpty(), key = { it.id }) { space ->
                            AllocationCard(space) { allocation = space }
                        }
                    }
                    SettingsPage.Password -> item { PasswordSettings(state, model::changePassword) }
                }
            }
        }
    }
    spaceDialog?.let { kind -> SpaceForm(kind, workspace, { spaceDialog = null }) { name, description, hue ->
        when (kind) { "join" -> model.joinSpace(name); "edit" -> model.updateSpace(name, description, hue); else -> model.createSpace(name, description, hue) }
        spaceDialog = null
    } }
    if (invite) InviteDialog(workspace?.role ?: "viewer", { invite = false }) { email, role -> invite = false; model.inviteMember(email, role) }
    remove?.let { member -> DecisionDialog("Удалить участника?", "${member.name ?: member.email ?: "Участник"} потеряет доступ к файлам этого пространства.", "Удалить", { remove = null }) { remove = null; model.removeMember(member) } }
    ownership?.let { member -> DecisionDialog("Передать пространство?", "${member.name ?: member.email ?: "Участник"} станет владельцем «${workspace?.name}». Ваша роль изменится на администратора.", "Передать", { ownership = null }) { ownership = null; model.transferOwnership(member) } }
    allocation?.let { space -> AllocationDialog(space, state.storageBag?.grantableBytes ?: 0, { allocation = null }) { bytes -> allocation = null; model.allocateStorage(space.id, bytes) } }
}

@Composable
fun AppearanceSettings(preferences: AppPreferences, update: ((AppPreferences) -> AppPreferences) -> Unit) {
    Column {
        SettingsCaption("ТЕМА")
        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeChoice.entries.forEach { choice ->
                val selected = preferences.theme == choice
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (selected) CudColors.Blue.copy(alpha = .10f) else CudColors.Panel)
                    .border(1.dp, if (selected) CudColors.Blue.copy(alpha = .45f) else CudColors.Line, RoundedCornerShape(16.dp))
                    .selectable(selected, role = Role.RadioButton) { update { it.copy(theme = choice) } }
                    .padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(when (choice) { ThemeChoice.Light -> CudIcons.LightMode; ThemeChoice.Dark -> CudIcons.DarkMode; else -> CudIcons.Sliders },
                        null, Modifier.size(22.dp), tint = if (selected) CudColors.Blue else CudColors.Muted)
                    Spacer(Modifier.height(6.dp))
                    Text(choice.label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Icon(CudIcons.CheckCircleOutline, null, Modifier.size(15.dp), tint = if (selected) CudColors.Blue else Color.Transparent)
                }
            }
        }

        SettingsCaption("АКЦЕНТ")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AccentChoice.entries.forEach { choice ->
                val selected = preferences.accent == choice
                val swatch = Color(if (LocalDarkTheme.current) choice.dark else choice.light)
                Column(Modifier.width(82.dp).selectable(selected, role = Role.RadioButton) { update { it.copy(accent = choice) } },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(swatch)
                        .border(2.dp, if (selected) CudColors.Ink else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        if (selected) Icon(CudIcons.Check, null, Modifier.size(18.dp), tint = Color.White)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(choice.label, style = MaterialTheme.typography.bodySmall, color = if (selected) CudColors.Ink else CudColors.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        SettingsCaption("ИКОНКИ")
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ArtworkPack.entries.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { choice ->
                        IconPackCard(choice, preferences, Modifier.weight(1f)) { update { it.copy(artwork = choice) } }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (preferences.artwork in setOf(ArtworkPack.Flat, ArtworkPack.Outline)) {
            SettingsCaption("ЦВЕТ ПАПОК")
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FolderTint.entries.forEach { tint ->
                    val selected = preferences.folderTint == tint
                    Column(Modifier.width(82.dp).selectable(selected, role = Role.RadioButton) { update { it.copy(folderTint = tint) } },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        CompositionLocalProvider(LocalAppPreferences provides preferences.copy(folderTint = tint)) {
                            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (selected) CudColors.Blue.copy(alpha = .08f) else Color.Transparent),
                                contentAlignment = Alignment.Center) {
                                FolderGlyph(Modifier.size(43.dp, 36.dp))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(tint.label, style = MaterialTheme.typography.bodySmall, color = if (selected) CudColors.Ink else CudColors.Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            Text("Цвет папок доступен для плоских и контурных иконок. Объёмные наборы уже содержат собственные оттенки.",
                style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
        }

        SettingsCaption("НАЧАЛЬНЫЙ ЭКРАН")
        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StartTab.entries.forEach { choice ->
                val selected = preferences.startTab == choice
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (selected) CudColors.Blue.copy(alpha = .10f) else CudColors.Panel)
                    .border(1.dp, if (selected) CudColors.Blue.copy(alpha = .45f) else CudColors.Line, RoundedCornerShape(16.dp))
                    .selectable(selected, role = Role.RadioButton) { update { it.copy(startTab = choice) } }
                    .padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(when (choice) { StartTab.Overview -> CudIcons.Home; StartTab.Files -> CudIcons.Folder; StartTab.Photos -> CudIcons.PhotoLibrary },
                        null, Modifier.size(22.dp), tint = if (selected) CudColors.Blue else CudColors.Muted)
                    Spacer(Modifier.height(6.dp))
                    Text(choice.label, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        SettingsCaption("ЭФФЕКТЫ")
        ToggleRow("Полупрозрачные меню", "Лёгкая прозрачность меню файла", preferences.glassPanels) { value -> update { it.copy(glassPanels = value) } }
        ToggleRow("Плавные анимации", "Учитывают настройки движения на телефоне", preferences.animations) { value -> update { it.copy(animations = value) } }
        ToggleRow("Миниатюры изображений", "Предпросмотр фотографий в списке, сетке и галерее", preferences.thumbnails) { value -> update { it.copy(thumbnails = value) } }

        SettingsCaption("ПЛОТНОСТЬ СПИСКА")
        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FileDensity.entries.forEach { choice ->
                val selected = preferences.density == choice
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (selected) CudColors.Blue.copy(alpha = .10f) else CudColors.Panel)
                    .border(1.dp, if (selected) CudColors.Blue.copy(alpha = .45f) else CudColors.Line, RoundedCornerShape(16.dp))
                    .selectable(selected, role = Role.RadioButton) { update { it.copy(density = choice) } }
                    .padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(choice.label, style = MaterialTheme.typography.bodyMedium)
                    Text(if (choice == FileDensity.Compact) "Больше строк" else "Больше воздуха",
                        style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                }
            }
        }
    }
}

private val artworkDescriptions = mapOf(
    ArtworkPack.Flat to "Цветные и лёгкие",
    ArtworkPack.Glass to "Объём и блики",
    ArtworkPack.Frosted to "Мягкое стекло",
    ArtworkPack.Outline to "Только контур",
)

@Composable
private fun IconPackCard(choice: ArtworkPack, preferences: AppPreferences, modifier: Modifier, onClick: () -> Unit) {
    val selected = preferences.artwork == choice
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(CudColors.Panel)
        .border(1.dp, if (selected) CudColors.Blue.copy(alpha = .45f) else CudColors.Line, RoundedCornerShape(16.dp))
        .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(12.dp)) {
        CompositionLocalProvider(LocalAppPreferences provides preferences.copy(artwork = choice)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FolderGlyph(Modifier.size(42.dp, 35.dp), count = 2)
                FileGlyph(CloudFile("", "Документ.pdf", 0, "application/pdf"), Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(choice.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (selected) Icon(CudIcons.CheckCircleOutline, null, Modifier.size(16.dp), tint = CudColors.Blue)
        }
        Text(artworkDescriptions[choice].orEmpty(), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SettingsCaption(text: String) { Text(text, Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 10.dp), style = MaterialTheme.typography.labelMedium, color = CudColors.Muted) }

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 24.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        RadioButton(selected, onClick = null)
    }
}

@Composable
fun ToggleRow(label: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(1f)) { Text(label, style = MaterialTheme.typography.bodyLarge); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = CudColors.Muted) }
        Switch(checked, onChange, enabled = enabled)
    }
}

private val spaceHues = listOf(212, 265, 162, 24, 330, 190, null)

@Composable
private fun SpaceForm(kind: String, workspace: Workspace?, onDismiss: () -> Unit, onSave: (String, String, Int?) -> Unit) {
    var name by remember { mutableStateOf(if (kind == "edit") workspace?.name.orEmpty() else "") }
    var description by remember { mutableStateOf(if (kind == "edit") workspace?.description.orEmpty() else "") }
    var hue by remember { mutableStateOf(if (kind == "edit") workspace?.accentHue else null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(when (kind) { "join" -> "По приглашению"; "edit" -> "Пространство"; else -> "Новое пространство" }) }, text = { Column {
        OutlinedTextField(name, { name = it }, label = { Text(if (kind == "join") "Код приглашения" else "Название") }, singleLine = true)
        if (kind != "join") {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(description, { description = it }, label = { Text("Описание") }, maxLines = 3)
            Spacer(Modifier.height(16.dp))
            Text("Цвет пространства", style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                spaceHues.forEach { value ->
                    val swatch = if (value == null) CudColors.Muted else spaceAccent(value)
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (value == null) CudColors.Surface else swatch)
                        .border(2.dp, if (hue == value) CudColors.Ink else Color.Transparent, CircleShape)
                        .clickable { hue = value }, contentAlignment = Alignment.Center) {
                        if (value == null) Icon(CudIcons.Sliders, "Автоматический цвет", Modifier.size(16.dp), tint = CudColors.Muted)
                        else if (hue == value) Icon(CudIcons.Check, null, Modifier.size(16.dp), tint = Color.White)
                    }
                }
            }
        }
    } }, confirmButton = { TextButton(enabled = name.trim().length in (if (kind == "join") 8 else 1)..(if (kind == "join") 64 else 80) && description.length <= 240, onClick = { onSave(name.trim(), description.trim(), hue) }) { Text(if (kind == "join") "Присоединиться" else "Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}

@Composable
private fun InviteDialog(role: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf("viewer") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Добавить участника") }, text = { Column {
        Text("Укажите почту аккаунта CudBox", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        OutlinedTextField(email, { email = it }, label = { Text("Почта") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true)
        listOf("viewer", "editor", "admin").filter { roleRank(it) < roleRank(role) }.forEach { value -> ChoiceRow(roleLabel(value), value == chosen) { chosen = value } }
    } }, confirmButton = { TextButton(enabled = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches(), onClick = { onSave(email.trim(), chosen) }) { Text("Добавить") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}

@Composable
private fun AllocationDialog(space: StorageAllocation, grantable: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    val unit = BigDecimal(1024L * 1024 * 1024)
    var value by remember { mutableStateOf(BigDecimal(space.grantedBytes).divide(unit, 3, java.math.RoundingMode.DOWN).stripTrailingZeros().toPlainString()) }
    val bytes = runCatching { BigDecimal(value.replace(',', '.')).multiply(unit).setScale(0, java.math.RoundingMode.DOWN).longValueExact() }.getOrNull()
    AlertDialog(onDismissRequest = onDismiss, title = { Text(space.name) }, text = { Column {
        Text("Занято ${formatBytes(space.usedBytes)}. Ещё можно выделить ${formatBytes(grantable)}.", style = MaterialTheme.typography.bodyMedium, color = CudColors.Muted)
        OutlinedTextField(value, { value = it }, label = { Text("Общий объём, ГБ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
        Text("Оставшееся место вернётся на личный диск.", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
    } }, confirmButton = { TextButton(enabled = bytes != null && bytes >= space.usedBytes && bytes <= space.grantedBytes + grantable, onClick = { bytes?.let(onSave) }) { Text("Выделить") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}

@Composable
fun StorageSummary(bag: StorageBag?, onSpaces: () -> Unit) {
    bag?.let {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(formatBytes(it.totalBytes), style = MaterialTheme.typography.headlineLarge)
            Text("Всего по вашему тарифу", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
            Spacer(Modifier.height(14.dp))
            Text("Можно выделить: ${formatBytes(it.grantableBytes)}", style = MaterialTheme.typography.bodyMedium)
            it.personal?.let { personal ->
                Text("Личный диск: ${formatBytes(personal.usedBytes)} из ${formatBytes(personal.allowanceBytes)}",
                    style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
            }
            if (it.overAllocated) Text("Пространствам выделено больше места, чем доступно по тарифу",
                color = CudColors.Error, style = MaterialTheme.typography.bodySmall)
        }
    }
    Button(onClick = onSpaces, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)) {
        Icon(CudIcons.Workspaces, null, Modifier.size(19.dp))
        Spacer(Modifier.width(9.dp))
        Text("Пространства")
    }
    SettingsCaption("ВАШИ ПРОСТРАНСТВА")
    if (bag?.spaces?.isEmpty() == true) Text("Создайте общее пространство, чтобы выделить ему место.",
        Modifier.padding(horizontal = 24.dp), color = CudColors.Muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun SettingsMainPage(
    user: User?,
    workspace: Workspace?,
    preferences: AppPreferences,
    sync: SyncSettings,
    canReadTrash: Boolean,
    onProfile: () -> Unit,
    onOpen: (SettingsPage) -> Unit,
    onLinks: () -> Unit,
    onTrash: () -> Unit,
    onLegal: (String) -> Unit,
) {
    val context = LocalContext.current
    val notificationsOn = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onProfile).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            UserAvatar(user, Modifier.size(50.dp))
            Column(Modifier.weight(1f)) {
                Text(user?.name?.takeIf { it.isNotBlank() } ?: "Профиль", style = MaterialTheme.typography.titleMedium,
                    color = CudColors.Ink, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(user?.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Аккаунт и способы входа", style = MaterialTheme.typography.bodySmall, color = CudColors.Blue,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(CudIcons.ChevronRight, null, Modifier.size(16.dp), tint = CudColors.Muted)
        }
    }
    SettingsCaption("АККАУНТ")
    SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
        ActionRow(CudIcons.Workspaces, "Пространства", workspace?.displayName() ?: "Создание, участники и права") { onOpen(SettingsPage.Spaces) }
        ActionRow(CudIcons.CloudQueue, "Распределение места", "Личный диск и пространства") { onOpen(SettingsPage.Storage) }
        ActionRow(CudIcons.Lock, "Пароль и безопасность", if (user?.hasPassword == true) "Пароль установлен" else "Установить пароль для входа") { onOpen(SettingsPage.Password) }
        ActionRow(CudIcons.Link, "Общие ссылки", "Ссылки на файлы и приглашения", onClick = onLinks)
        if (canReadTrash) ActionRow(CudIcons.DeleteOutline, "Корзина", "Удалённые файлы", onClick = onTrash)
    }
    SettingsCaption("ПРИЛОЖЕНИЕ")
    SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
        ActionRow(CudIcons.Palette, "Оформление", "${preferences.theme.label} · ${preferences.accent.label} · ${preferences.artwork.label}") { onOpen(SettingsPage.Appearance) }
        ActionRow(CudIcons.Sync, "Синхронизация", syncStatusText(sync)) { onOpen(SettingsPage.Sync) }
        ActionRow(CudIcons.UploadFile, "Передачи", if (preferences.wifiOnly) "Безлимитное подключение" else "Любая сеть") { onOpen(SettingsPage.Transfers) }
        ActionRow(CudIcons.Bell, "Уведомления", if (notificationsOn) "Включены" else "Выключены в системе") {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }
    }
    SettingsCaption("ДАННЫЕ")
    SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
        ActionRow(CudIcons.Inventory2, "Кэш и хранилище", "Миниатюры и временные файлы") { onOpen(SettingsPage.Cache) }
    }
    SettingsCaption("ПОДДЕРЖКА")
    SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
        ActionRow(CudIcons.Info, "О приложении", "Версия ${BuildConfig.VERSION_NAME}") { onOpen(SettingsPage.About) }
        ActionRow(CudIcons.Description, "Условия сервиса") { onLegal("terms") }
        ActionRow(CudIcons.Policy, "Конфиденциальность") { onLegal("privacy") }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
fun AccountSettingsPage(
    state: AppState,
    onRename: () -> Unit,
    onVerify: () -> Unit,
    onPassword: () -> Unit,
    onStorage: () -> Unit,
    onSpaces: () -> Unit,
    onLink: (String) -> Unit,
    onUnlink: (String) -> Unit,
    onLogout: () -> Unit,
) {
    val account = state.account
    val user = account?.user
    val providers = user?.providers.orEmpty()
    val available = state.providers.filter { it.enabled }.map { it.id }
    val methods = (providers + available.filter { it !in providers }).distinct()
    val verified = user?.emailVerifiedAt != null
    val canVerify = account?.server?.mail == true
    var pendingUnlink by remember { mutableStateOf<String?>(null) }

    Column(Modifier.padding(bottom = 20.dp)) {
        SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                UserAvatar(user, Modifier.size(78.dp))
                Spacer(Modifier.height(12.dp))
                Text(user?.name?.takeIf { it.isNotBlank() } ?: "Ваш аккаунт",
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(user?.email.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = CudColors.Muted,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    StatusChip(if (verified) "Почта подтверждена" else "Почта не подтверждена", verified)
                    if (user?.hasPassword == true) StatusChip("Пароль", true)
                }
            }
        }

        SettingsCaption("ЛИЧНЫЕ ДАННЫЕ")
        SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
            ActionRow(CudIcons.PersonOutline, "Имя", user?.name?.takeIf { it.isNotBlank() } ?: "Не указано", onClick = onRename)
            HorizontalDivider(Modifier.padding(start = 58.dp, end = 20.dp), color = CudColors.Line)
            ActionRow(CudIcons.Mail, "Почта", user?.email.orEmpty(), enabled = !verified && canVerify, onClick = onVerify)
            HorizontalDivider(Modifier.padding(start = 58.dp, end = 20.dp), color = CudColors.Line)
            ActionRow(CudIcons.Lock, "Пароль", if (user?.hasPassword == true) "Установлен · можно изменить" else "Не установлен", onClick = onPassword)
        }

        if (!verified) {
            SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(CudIcons.Mail, null, Modifier.size(21.dp), tint = if (canVerify) CudColors.Blue else CudColors.Muted)
                    Column(Modifier.weight(1f)) {
                        Text(if (canVerify) "Подтвердите адрес почты" else "Подтверждение недоступно",
                            style = MaterialTheme.typography.bodyLarge)
                        Text(if (canVerify) "Письмо придёт на ${user?.email.orEmpty()}" else "Сервер не отправляет письма",
                            style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                    }
                    if (canVerify) TextButton(onClick = onVerify, enabled = !state.busy) { Text("Отправить") }
                }
            }
        }

        SettingsCaption("СПОСОБЫ ВХОДА")
        SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
            if (methods.isEmpty()) {
                ActionRow(CudIcons.Mail, "Почта и пароль",
                    if (user?.hasPassword == true) "Вход по адресу и паролю" else "Пароль пока не установлен",
                    onClick = onPassword)
            } else {
                methods.forEachIndexed { index, provider ->
                    ProviderRow(provider, linked = provider in providers,
                        canUnlink = user?.hasPassword == true || providers.size > 1, enabled = !state.busy,
                        onLink = { onLink(provider) }, onUnlink = { pendingUnlink = provider })
                    if (index != methods.lastIndex) HorizontalDivider(Modifier.padding(start = 70.dp, end = 20.dp), color = CudColors.Line)
                }
            }
            if (user?.hasPassword != true) {
                HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp), color = CudColors.Line)
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(CudIcons.Lock, null, Modifier.size(21.dp), tint = CudColors.Muted)
                    Column(Modifier.weight(1f)) {
                        Text("Пароль не установлен", style = MaterialTheme.typography.bodyLarge)
                        Text(if (providers.size <= 1) "Это единственный способ входа. Установите пароль, чтобы не потерять доступ."
                            else "Пароль добавит запасной способ входа.", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                    }
                    TextButton(onClick = onPassword) { Text("Установить") }
                }
            }
        }
        Text("Новый способ входа привязывается через браузер: подтвердите ту же почту у провайдера и вернитесь в приложение.",
            style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))

        SettingsCaption("ТАРИФ И МЕСТО")
        SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
            val quota = account?.usage?.storage
            ActionRow(CudIcons.CloudQueue, "Хранилище",
                if (quota != null) "${account?.plan?.name ?: "Тариф"} · ${formatBytes(quota.usedBytes)} из ${formatBytes(quota.allowanceBytes)}"
                else account?.plan?.name ?: "Тариф и место", onClick = onStorage)
            HorizontalDivider(Modifier.padding(start = 58.dp, end = 20.dp), color = CudColors.Line)
            ActionRow(CudIcons.Workspaces, "Пространства",
                "${account?.workspaces?.size ?: 0} доступно · ${account?.workspace?.displayName().orEmpty()}", onClick = onSpaces)
        }

        if (user?.createdAt != null) {
            SettingsCaption("АККАУНТ")
            SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
                ActionRow(CudIcons.Info, "Создан", formatDate(user.createdAt), enabled = false, onClick = {})
            }
        }

        SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            ActionRow(CudIcons.Logout, "Выйти из аккаунта", danger = true, onClick = onLogout)
        }
    }

    pendingUnlink?.let { provider ->
        DecisionDialog("Отвязать ${providerLabel(provider)}?",
            "Вход через ${providerLabel(provider)} больше не будет доступен. Остальные способы входа сохранятся.",
            "Отвязать", { pendingUnlink = null }) {
            pendingUnlink = null
            onUnlink(provider)
        }
    }
}

@Composable
private fun StatusChip(text: String, positive: Boolean) {
    val color = if (positive) CudColors.Blue else CudColors.Error
    Row(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = .10f)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(if (positive) CudIcons.CheckCircleOutline else CudIcons.ErrorOutline, null, Modifier.size(13.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
fun MiniChip(text: String, color: Color) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = .10f)).padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium, color = color)
}

fun providerLabel(provider: String): String = when (provider) {
    "google" -> "Google"
    "github" -> "GitHub"
    "discord" -> "Discord"
    else -> provider.replaceFirstChar { it.uppercase() }
}

fun providerSummary(user: User?): String? {
    val linked = user?.providers.orEmpty().map(::providerLabel)
    return when {
        linked.isEmpty() && user?.hasPassword == true -> "Вход по паролю"
        linked.isEmpty() -> null
        user?.hasPassword == true -> linked.joinToString(" · ") + " · пароль"
        else -> linked.joinToString(" · ")
    }
}

@Composable
private fun ProviderRow(provider: String, linked: Boolean, canUnlink: Boolean, enabled: Boolean,
                        onLink: () -> Unit, onUnlink: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
            .background(if (linked) CudColors.Surface else CudColors.Surface.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
            val icon = when (provider) {
                "google" -> R.drawable.provider_google
                "github" -> R.drawable.provider_github
                "discord" -> R.drawable.provider_discord
                else -> null
            }
            if (icon != null) Image(painterResource(icon), null, Modifier.size(21.dp),
                colorFilter = if (provider == "github" && LocalDarkTheme.current) ColorFilter.tint(Color.White) else null)
            else Icon(CudIcons.Link, null, Modifier.size(21.dp), tint = CudColors.Muted)
        }
        Column(Modifier.weight(1f)) {
            Text(providerLabel(provider), style = MaterialTheme.typography.bodyLarge)
            Text(when {
                !linked -> "Не привязан · та же почта, что в аккаунте"
                canUnlink -> "Привязан"
                else -> "Привязан · единственный способ входа"
            }, style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        }
        if (linked) TextButton(onClick = onUnlink, enabled = canUnlink && enabled) { Text("Отвязать") }
        else TextButton(onClick = onLink, enabled = enabled) { Text("Привязать") }
    }
}

@Composable
fun SpacesIntro(count: Int, busy: Boolean, onCreate: () -> Unit, onJoin: () -> Unit) {
    Column {
        SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(CudColors.Blue.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
                    Icon(CudIcons.Workspaces, null, Modifier.size(25.dp), tint = CudColors.Blue)
                }
                Column(Modifier.weight(1f)) {
                    Text("Ваши пространства", style = MaterialTheme.typography.titleMedium)
                    Text("${spaceCount(count)} · переключение без выхода из аккаунта",
                        style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                }
            }
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onCreate, enabled = !busy, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(CudIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(7.dp)); Text("Создать")
            }
            OutlinedButton(onClick = onJoin, enabled = !busy, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(CudIcons.Link, null, Modifier.size(18.dp)); Spacer(Modifier.width(7.dp)); Text("По коду")
            }
        }
        Text("Код приглашения выдаёт владелец пространства.", style = MaterialTheme.typography.bodySmall,
            color = CudColors.Muted, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
        SettingsCaption("ВСЕ ПРОСТРАНСТВА")
    }
}

@Composable
fun EmptySpacesCard() {
    SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(CudIcons.Workspaces, null, Modifier.size(32.dp), tint = CudColors.Muted)
            Text("Пока только личное пространство", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
            Text("Создайте общее пространство для команды или присоединитесь по коду приглашения.",
                style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun SpaceOverviewCard(
    space: Workspace,
    current: Boolean,
    busy: Boolean,
    canMembers: Boolean,
    canSettings: Boolean,
    onOpen: () -> Unit,
    onMembers: () -> Unit,
    onSettings: () -> Unit,
) {
    val accent = spaceAccent(space.accentHue)
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(CudColors.Panel).border(1.dp, if (current) accent.copy(alpha = .38f) else CudColors.Line, RoundedCornerShape(20.dp))
        .padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WorkspaceGlyph(space, Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(space.displayName(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (current) MiniChip("Текущее", accent)
                }
                Text(space.description?.takeIf { it.isNotBlank() } ?: roleLabel(space.role),
                    style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (current) Icon(CudIcons.CheckCircleOutline, "Текущее пространство", Modifier.size(21.dp), tint = accent)
            else TextButton(onClick = onOpen, enabled = !busy) { Text("Открыть") }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniChip(roleLabel(space.role), CudColors.Muted)
            if (space.kind == "personal") MiniChip("Личное", CudColors.Muted)
            space.plan?.let { MiniChip(it.name, accent) }
        }
        space.usage?.let { StorageStrip(it, "", Modifier.padding(top = 12.dp), accent) }
        if (current && space.kind != "personal" && (canMembers || canSettings)) {
            Row(Modifier.padding(top = 4.dp)) {
                if (canMembers) TextButton(onClick = onMembers) { Text("Участники") }
                if (canSettings) TextButton(onClick = onSettings) { Text("Настроить") }
            }
        }
    }
}

@Composable
fun spaceAccent(hue: Int?): Color = if (hue == null) CudColors.Blue
else Color.hsv(hue.toFloat().coerceIn(0f, 359f), .55f, if (LocalDarkTheme.current) .78f else .72f)

@Composable
fun WorkspaceGlyph(space: Workspace, modifier: Modifier = Modifier) {
    val accent = spaceAccent(space.accentHue)
    Box(modifier.clip(RoundedCornerShape(15.dp)).background(accent.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
        Icon(if (space.kind == "personal") CudIcons.PersonOutline else CudIcons.Workspaces, null,
            Modifier.size(24.dp), tint = accent)
    }
}

@Composable
fun SpaceSettingsPage(
    workspace: Workspace?,
    access: SpaceAccess?,
    memberCount: Int?,
    busy: Boolean,
    onEdit: () -> Unit,
    onMembers: () -> Unit,
    onStorage: () -> Unit,
    onToggleAccess: (Boolean) -> Unit,
    onShareInvite: (String) -> Unit,
) {
    Column(Modifier.padding(bottom = 20.dp)) {
        workspace?.let { space ->
            SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    WorkspaceGlyph(space, Modifier.size(54.dp))
                    Column(Modifier.weight(1f)) {
                        Text(space.displayName(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${roleLabel(space.role)} · ${space.plan?.name ?: "Пространство"}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                        space.usage?.let { StorageStrip(it, "", Modifier.padding(top = 8.dp), spaceAccent(space.accentHue)) }
                    }
                }
            }
        }
        SettingsCaption("ПРОСТРАНСТВО")
        SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
            ActionRow(CudIcons.Edit, "Название, описание и цвет", workspace?.description?.takeIf { it.isNotBlank() } ?: "Настроить оформление", onClick = onEdit)
            HorizontalDivider(Modifier.padding(start = 58.dp, end = 20.dp), color = CudColors.Line)
            ActionRow(CudIcons.Users, "Участники", memberCount?.let { "$it ${if (it == 1) "участник" else "участников"} · роли и доступ" } ?: "Роли и доступ", onClick = onMembers)
            HorizontalDivider(Modifier.padding(start = 58.dp, end = 20.dp), color = CudColors.Line)
            ActionRow(CudIcons.CloudQueue, "Место пространства",
                workspace?.usage?.let { "${formatBytes(it.usedBytes)} из ${formatBytes(it.allowanceBytes)}" } ?: "Распределение места", onClick = onStorage)
        }
        if (workspace?.can("invite.link") == true && access != null) {
            SettingsCaption("ПРИГЛАШЕНИЯ")
            SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
                ToggleRow("Вход по приглашению", "Новые участники смогут просматривать файлы", access.open, !busy) { onToggleAccess(it) }
                access.joinCode?.let { code ->
                    HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp), color = CudColors.Line)
                    ActionRow(CudIcons.Link, "Поделиться приглашением", "Код ${code.take(10)}…", onClick = { onShareInvite(code) })
                }
            }
        }
        if (workspace?.kind == "personal") {
            Text("Личное пространство видно только вам. Для совместной работы создайте отдельное пространство.",
                style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
        }
    }
}

@Composable
fun MembersHeader(workspace: Workspace?, count: Int?, busy: Boolean, canInvite: Boolean, onInvite: () -> Unit) {
    Column {
        SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                workspace?.let { WorkspaceGlyph(it, Modifier.size(50.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(workspace?.displayName() ?: "Участники", style = MaterialTheme.typography.titleMedium)
                    Text("${if (count == null) "Участники" else memberCount(count)} · ${workspace?.role?.let(::roleLabel) ?: "доступ"}",
                        style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                }
            }
        }
        if (canInvite) Button(onClick = onInvite, enabled = !busy, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(CudIcons.UserPlus, null, Modifier.size(19.dp)); Spacer(Modifier.width(9.dp)); Text("Добавить участника")
        }
        SettingsCaption("УЧАСТНИКИ")
    }
}

@Composable
fun AllocationCard(space: StorageAllocation, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(CudColors.Panel).border(1.dp, CudColors.Line, RoundedCornerShape(20.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(CudColors.Surface), contentAlignment = Alignment.Center) {
                Icon(CudIcons.Workspaces, null, Modifier.size(21.dp), tint = CudColors.Muted)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(space.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${formatBytes(space.usedBytes)} из ${formatBytes(space.grantedBytes)}", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
            }
            TextButton(onClick = onClick) { Text("Изменить") }
        }
        val target = if (space.grantedBytes > 0) (space.usedBytes.toFloat() / space.grantedBytes).coerceIn(0f, 1f) else 0f
        LinearProgressIndicator(progress = { target }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(4.dp).clip(CircleShape),
            color = CudColors.Blue, trackColor = CudColors.Surface, drawStopIndicator = {})
    }
}

@OptIn(coil.annotation.ExperimentalCoilApi::class)
@Composable
fun CacheSettingsPage() {
    val context = LocalContext.current
    val loader = context.imageLoader
    var cacheBytes by remember { mutableLongStateOf(loader.diskCache?.size ?: 0L) }
    var cleared by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 20.dp)) {
        SettingsCaption("КЭШ ИЗОБРАЖЕНИЙ")
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text(formatBytes(cacheBytes), style = MaterialTheme.typography.headlineLarge)
            Text("Миниатюры, обложки и просмотренные фотографии", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        }
        SettingsGroup(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                Icon(CudIcons.Inventory2, null, Modifier.size(22.dp), tint = CudColors.Muted)
                Column(Modifier.weight(1f)) {
                    Text("Кэш на этом телефоне", style = MaterialTheme.typography.bodyLarge)
                    Text("До 128 МБ · не занимает место в облаке", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
                }
            }
        }
        Button(onClick = {
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
            cacheBytes = loader.diskCache?.size ?: 0L
            cleared = true
        }, enabled = cacheBytes > 0, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().heightIn(min = 50.dp),
            shape = RoundedCornerShape(14.dp)) { Text("Очистить кэш") }
        if (cleared) Text("Кэш очищен. Фотографии загрузятся снова при открытии.",
            style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        Text("Кэш ускоряет листание галереи и повторное открытие снимков. Удаление кэша не затрагивает файлы в CudBox.",
            style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
    }
}

@Composable
fun AboutSettingsPage(actions: HomeActions) {
    Column(Modifier.padding(bottom = 20.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CloudLogo(Modifier.size(64.dp, 46.dp))
            Text("CudBox", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 10.dp))
            Text("Версия ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android",
                style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        }
        SettingsGroup(Modifier.padding(horizontal = 20.dp)) {
            ActionRow(CudIcons.Description, "Условия сервиса") { actions.legal("terms") }
            ActionRow(CudIcons.Policy, "Конфиденциальность") { actions.legal("privacy") }
        }
        SettingsCaption("ЧТО НОВОГО В 0.5")
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "Плавающая полупрозрачная навигация и тонкие обводки вместо теней.",
                "Новая структура настроек: аккаунт, приложение, данные и поддержка.",
                "Фото профиля из Google, GitHub или Discord.",
                "Быстрый переход к пространствам из распределения места.",
                "Плавный обзор: меньше теней и лишних пересчётов при прокрутке.",
            ).forEach { line ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(Modifier.padding(top = 7.dp).size(4.dp).clip(RoundedCornerShape(50)).background(CudColors.Blue))
                    Text(line, style = MaterialTheme.typography.bodyMedium, color = CudColors.Muted)
                }
            }
        }
        Text("Нативный клиент CudBox для Android. Настоящий логотип, MiSans и фирменный синий.",
            style = MaterialTheme.typography.bodySmall, color = CudColors.Muted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp))
    }
}

@Composable
private fun PasswordSettings(state: AppState, onSave: (String, String) -> Unit) {
    var current by remember { mutableStateOf("") }; var next by remember { mutableStateOf("") }; var confirmation by remember { mutableStateOf("") }; var visible by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.account?.user?.hasPassword == true) PasswordField(current, { current = it }, "Текущий пароль", !state.busy, visible, { visible = !visible })
        PasswordField(next, { next = it }, "Новый пароль", !state.busy, visible, { visible = !visible })
        PasswordField(confirmation, { confirmation = it }, "Повторите пароль", !state.busy, visible, { visible = !visible })
        Text("От 8 символов и хотя бы одна цифра", style = MaterialTheme.typography.bodySmall, color = CudColors.Muted)
        Button(enabled = !state.busy && next.length >= 8 && next.any(Char::isDigit) && next == confirmation && (state.account?.user?.hasPassword != true || current.isNotEmpty()),
            onClick = { onSave(current, next); current = ""; next = ""; confirmation = "" }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) { Text("Сохранить пароль") }
    }
}

@Composable
fun DecisionDialog(title: String, message: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) }, confirmButton = { TextButton(onClick = onConfirm) { Text(action) } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}

fun roleLabel(role: String): String = when (role) { "owner" -> "Владелец"; "admin" -> "Администратор"; "editor" -> "Редактор"; else -> "Наблюдатель" }

fun spaceCount(count: Int): String = "$count " + when {
    count % 100 in 11..14 -> "пространств"; count % 10 == 1 -> "пространство"
    count % 10 in 2..4 -> "пространства"; else -> "пространств"
}

fun memberCount(count: Int): String = "$count " + when {
    count % 100 in 11..14 -> "участников"; count % 10 == 1 -> "участник"
    count % 10 in 2..4 -> "участника"; else -> "участников"
}
fun roleRank(role: String): Int = when (role) { "owner" -> 4; "admin" -> 3; "editor" -> 2; else -> 1 }

data class RelocatePrompt(val file: CloudFile? = null, val folder: CloudFolder? = null, val copy: Boolean = false, val files: List<CloudFile> = emptyList())

@Composable
fun FolderDestination(state: AppState, prompt: RelocatePrompt, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var prefix by remember { mutableStateOf("") }
    val disk = state.account?.disk?.slug ?: "disk"
    val folders = directoryLevel(state.files.filter { it.projectSlug == disk }, disk, prefix).folders.filter { prompt.folder == null || !it.prefix.startsWith(prompt.folder.prefix) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (prompt.copy) "Копировать в папку" else "Переместить в папку") }, text = { Column(Modifier.heightIn(max = 340.dp)) {
        Text(if (prefix.isEmpty()) "Мой диск" else prefix.trimEnd('/'), style = MaterialTheme.typography.titleSmall)
        if (prefix.isNotEmpty()) TextButton(onClick = { prefix = parentPrefix(prefix) }) { Icon(CudIcons.ArrowBack, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); Text("На уровень выше") }
        LazyColumn { items(folders, key = { it.prefix }) { folder -> ActionRow(CudIcons.Folder, folder.name) { prefix = folder.prefix } } }
    } }, confirmButton = { TextButton(onClick = { onConfirm(prefix) }) { Text(if (prompt.copy) "Копировать сюда" else "Переместить сюда") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}
