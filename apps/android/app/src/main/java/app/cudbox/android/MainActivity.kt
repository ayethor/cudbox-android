package app.cudbox.android

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.browser.customtabs.CustomTabsIntent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cudbox.android.data.CloudFile
import app.cudbox.android.data.CloudLink
import app.cudbox.android.data.CloudFolder
import app.cudbox.android.data.ThemeChoice
import app.cudbox.android.data.validateLeaf
import app.cudbox.android.data.failureMessage
import app.cudbox.android.ui.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        if (savedInstanceState == null) receiveShare(intent)
        setContent {
            val preferences by model.preferences.collectAsStateWithLifecycle()
            CudBoxTheme(preferences) {
                val dark = LocalDarkTheme.current
                SideEffect {
                    val bar = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
                }
                CudBoxRoot(model)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShare(intent)
    }

    @Suppress("DEPRECATION")
    private fun receiveShare(intent: Intent?) {
        if (intent?.action !in setOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) return
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        model.acceptIncoming(uris)
    }
}

private data class NamePrompt(val kind: String, val initial: String = "", val file: CloudFile? = null, val folder: CloudFolder? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CudBoxRoot(model: AppViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val preferences by model.preferences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var addSheet by remember { mutableStateOf(false) }
    var workspaceSheet by remember { mutableStateOf(false) }
    var actionsFile by remember { mutableStateOf<CloudFile?>(null) }
    var actionsFolder by remember { mutableStateOf<CloudFolder?>(null) }
    var deleteFolder by remember { mutableStateOf<CloudFolder?>(null) }
    var relocate by remember { mutableStateOf<RelocatePrompt?>(null) }
    var preview by remember { mutableStateOf<CloudFile?>(null) }
    var deleteFile by remember { mutableStateOf<CloudFile?>(null) }
    var deleteFiles by remember { mutableStateOf<List<CloudFile>>(emptyList()) }
    var revokeLink by remember { mutableStateOf<CloudLink?>(null) }
    var logout by remember { mutableStateOf(false) }
    var namePrompt by remember { mutableStateOf<NamePrompt?>(null) }
    var pendingUploads by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var overwriteCount by remember { mutableIntStateOf(0) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun prepareUpload(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val original = state.session
        scope.launch {
            try {
                val collisions = model.uploadConflicts(uris)
                if (model.state.value.session?.generation != original?.generation || model.state.value.session?.workspaceId != original?.workspaceId) return@launch
                if (collisions > 0) { pendingUploads = uris; overwriteCount = collisions }
                else { askNotifications(); model.upload(uris) }
            } catch (error: Exception) { snackbar.showSnackbar(failureMessage(error)) }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        prepareUpload(uris)
    }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val file = model.pendingDownload
        model.pendingDownload = null
        if (uri != null && file != null) { askNotifications(); model.download(file, uri) }
    }
    fun download(file: CloudFile) { model.pendingDownload = file; savePicker.launch(file.name) }
    fun openLegal(page: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://my-cudbox.cv/$page"))) }
    }
    fun share(url: String, title: String) {
        if (Uri.parse(url).scheme !in setOf("https", "http")) return
        try {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, url); putExtra(Intent.EXTRA_SUBJECT, title)
            }, "Поделиться ссылкой"))
        } catch (_: ActivityNotFoundException) { scope.launch { snackbar.showSnackbar("На телефоне нет приложения для отправки ссылки") } }
    }

    var pendingProviderLink by remember { mutableStateOf(false) }
    LaunchedEffect(model) {
        model.events.collect { event ->
            when (event) {
                is UiEvent.Message -> snackbar.showSnackbar(event.text)
                is UiEvent.ShareLink -> share(event.url, event.title)
                is UiEvent.OpenLogin -> {
                    runCatching {
                        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(event.url))
                    }.onFailure { model.cancelBrowserLogin(); snackbar.showSnackbar("Откройте браузер на телефоне и повторите вход") }
                }
                is UiEvent.OpenProviderLink -> {
                    runCatching {
                        pendingProviderLink = true
                        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(event.url))
                        scope.launch { snackbar.showSnackbar("Завершите привязку в браузере и вернитесь в CudBox") }
                    }.onFailure {
                        pendingProviderLink = false
                        snackbar.showSnackbar("Не удалось открыть браузер для привязки ${providerLabel(event.provider)}")
                    }
                }
            }
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val awaitingProviderLink = rememberUpdatedState(pendingProviderLink)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingProviderLink.value) {
                pendingProviderLink = false
                model.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.session?.generation, state.session?.workspaceId) {
        actionsFile = null; actionsFolder = null; deleteFolder = null; relocate = null; preview = null; deleteFile = null; deleteFiles = emptyList(); namePrompt = null; revokeLink = null
        pendingUploads = emptyList(); overwriteCount = 0; addSheet = false
    }
    BackHandler(enabled = state.settings != null || state.showTrash || state.tab != AppTab.Overview || state.browserLogin || state.searchOpen || state.selected.isNotEmpty()) {
        if (state.browserLogin) model.cancelBrowserLogin() else model.back()
    }

    Box(Modifier.fillMaxSize()) {
        when {
            state.initializing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CloudLogo(Modifier.size(46.dp, 50.dp)) }
            state.session == null -> AuthScreen(state.busy, state.authError, model::signIn, model::forgotPassword, model::clearAuthError, ::openLegal,
                providers = state.providers, onProvider = model::browserSignIn, browserLogin = state.browserLogin,
                onCancelBrowser = model::cancelBrowserLogin, onTheme = { model.updatePreferences { it.copy(theme = if (preferences.theme == ThemeChoice.Dark) ThemeChoice.Light else ThemeChoice.Dark) } })
            else -> {
                val actions = remember(model, context, scope, snackbar, picker, savePicker) { HomeActions(
                tab = model::setTab, navigate = model::navigate, query = model::setQuery, filter = model::setFilter,
                sort = model::setSort, grid = model::toggleGrid,
                refresh = { model.state.value.let { current -> when { current.showTrash -> model.loadTrash(); current.tab == AppTab.Links -> model.loadLinks(); else -> model.refresh() } } },
                file = { preview = it }, more = { actionsFile = it }, folderMore = { actionsFolder = it }, add = { addSheet = true }, workspaces = { workspaceSheet = true },
                trash = model::openTrash, closeTrash = model::closeTrash, restore = model::restore,
                profileName = { namePrompt = NamePrompt("profile", model.state.value.account?.user?.name.orEmpty()) }, verify = model::verifyEmail,
                logout = { logout = true }, shareLink = { share(it.url, it.title) }, revokeLink = { revokeLink = it },
                cancelTransfer = model::cancelTransfer, dismissTransfer = model::dismissTransfer,
                incoming = { prepareUpload(model.state.value.incoming) }, dismissIncoming = model::clearIncoming, legal = ::openLegal,
                settings = model::openSettings, closeSettings = model::closeSettings,
                back = model::back, search = model::openSearch, closeSearch = model::closeSearch,
                select = model::select, selectAll = model::selectAll, clearSelection = model::clearSelection,
                copySelected = { model.state.value.let { current -> relocate = RelocatePrompt(files = current.files.filter { it.id in current.selected }, copy = true) } },
                moveSelected = { model.state.value.let { current -> relocate = RelocatePrompt(files = current.files.filter { it.id in current.selected }) } },
                deleteSelected = { model.state.value.let { current -> deleteFiles = current.files.filter { it.id in current.selected } } },
                ) }
                HomeScreen(state, actions, settingsContent = { SettingsScreen(state, preferences, model, actions) })
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = if (state.session == null) 12.dp else 90.dp))
    }

    if (addSheet) {
        ModalBottomSheet(onDismissRequest = { addSheet = false }, containerColor = MaterialTheme.colorScheme.surface) {
            Text("Добавить на диск", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
            ActionRow(CudIcons.UploadFile, "Загрузить файлы", "Документы, фото и видео с телефона") { addSheet = false; picker.launch(arrayOf("*/*")) }
            ActionRow(CudIcons.CreateNewFolder, "Новая папка") { addSheet = false; namePrompt = NamePrompt("folder") }
            Text(if (state.prefix.isEmpty() || state.tab != AppTab.Files) "В ${state.account?.workspace?.displayName() ?: "пространство"}" else "В папку ${state.prefix.trimEnd('/')}",
                style = MaterialTheme.typography.bodySmall, color = CudColors.Muted, modifier = Modifier.padding(24.dp))
            Spacer(Modifier.height(12.dp))
        }
    }
    if (workspaceSheet) {
        ModalBottomSheet(onDismissRequest = { workspaceSheet = false }, containerColor = MaterialTheme.colorScheme.surface) {
            Text("Пространства", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(24.dp))
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                state.account?.workspaces?.forEach { space -> item(key = space.id) {
                    ActionRow(if (space.kind == "personal") CudIcons.PersonOutline else CudIcons.Workspaces,
                        if (space.kind == "personal") "Личное пространство" else space.name,
                        if (space.id == state.account?.workspace?.id) "Выбрано" else space.name, enabled = !state.busy) {
                        workspaceSheet = false; model.switchWorkspace(space)
                    }
                } }
            }
            ActionRow(CudIcons.Settings, "Управлять пространствами") { workspaceSheet = false; model.openSettings(SettingsPage.Spaces) }
            Spacer(Modifier.height(24.dp))
        }
    }
    actionsFile?.let { file ->
        ModalBottomSheet(onDismissRequest = { actionsFile = null }, containerColor = CudColors.Panel.copy(alpha = if (preferences.glassPanels) .97f else 1f), shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            FileActions(file, state, FileCommands(
                open = { actionsFile = null; preview = file }, download = { actionsFile = null; download(file) },
                share = { actionsFile = null; model.createLink(file) }, star = { actionsFile = null; model.star(file) },
                select = { actionsFile = null; model.select(file) },
                move = { actionsFile = null; relocate = RelocatePrompt(file = file) },
                copy = { actionsFile = null; relocate = RelocatePrompt(file = file, copy = true) },
                rename = { actionsFile = null; namePrompt = NamePrompt("file", file.name, file) },
                delete = { actionsFile = null; deleteFile = file },
            ))
        }
    }
    actionsFolder?.let { folder ->
        ModalBottomSheet(onDismissRequest = { actionsFolder = null }, containerColor = MaterialTheme.colorScheme.surface) {
            Text(folder.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(24.dp))
            ActionRow(CudIcons.Move, "Переместить", enabled = !state.busy) { actionsFolder = null; relocate = RelocatePrompt(folder = folder) }
            ActionRow(CudIcons.Copy, "Копировать", enabled = !state.busy) { actionsFolder = null; relocate = RelocatePrompt(folder = folder, copy = true) }
            ActionRow(CudIcons.Edit, "Переименовать", enabled = !state.busy) { actionsFolder = null; namePrompt = NamePrompt("rename-folder", folder.name, folder = folder) }
            if (state.account?.workspace?.can("file.delete") == true) ActionRow(CudIcons.DeleteOutline, "В корзину", enabled = !state.busy, danger = true) { actionsFolder = null; deleteFolder = folder }
            Spacer(Modifier.height(24.dp))
        }
    }
    relocate?.let { prompt -> FolderDestination(state, prompt, { relocate = null }) { into ->
        relocate = null
        prompt.file?.let { model.relocate(it, into, prompt.copy) }
        prompt.folder?.let { model.relocateFolder(it, into, prompt.copy) }
        if (prompt.files.isNotEmpty()) model.relocateFiles(prompt.files, into, prompt.copy)
    } }
    namePrompt?.let { prompt ->
        var value by remember(prompt) { mutableStateOf(prompt.initial) }
        var error by remember(prompt) { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { namePrompt = null }, title = { Text(when (prompt.kind) { "folder" -> "Новая папка"; "rename-folder" -> "Переименовать папку"; "profile" -> "Ваше имя"; else -> "Переименовать файл" }) },
            text = { Column {
                OutlinedTextField(value, { value = it; error = null }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (prompt.kind == "profile") "Имя" else "Название") }, isError = error != null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                error?.let { Text(it, color = CudColors.Error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            } }, confirmButton = { TextButton(onClick = {
                try {
                    if (prompt.kind == "profile") { require(value.trim().length <= 80) { "Не больше 80 символов" }; model.renameProfile(value) }
                    else {
                        val clean = validateLeaf(value, folder = prompt.kind in setOf("folder", "rename-folder"))
                        if (prompt.kind == "folder") {
                            val prefix = if (state.tab == AppTab.Files && !state.searchOpen) state.prefix else ""
                            val duplicate = state.files.any { it.displayPath(state.account?.disk?.slug ?: "disk").startsWith("$prefix$clean/", ignoreCase = true) }
                            require(!duplicate) { "Папка с таким названием уже есть" }; model.createFolder(clean)
                        } else if (prompt.kind == "rename-folder") prompt.folder?.let { model.renameFolder(it, clean) }
                        else prompt.file?.let { model.rename(it, clean) }
                    }
                    namePrompt = null
                } catch (invalid: IllegalArgumentException) { error = invalid.message }
            }) { Text("Сохранить") } }, dismissButton = { TextButton(onClick = { namePrompt = null }) { Text("Отмена") } })
    }
    deleteFile?.let { file -> ConfirmDialog("Переместить в корзину?", "«${file.name}» можно будет восстановить в течение срока хранения по вашему тарифу.", "В корзину", { deleteFile = null }) { deleteFile = null; model.delete(file) } }
    if (deleteFiles.isNotEmpty()) ConfirmDialog("Переместить в корзину?", "${fileCount(deleteFiles.size)} можно будет восстановить в течение срока хранения по тарифу.", "В корзину", { deleteFiles = emptyList() }) {
        val selected = deleteFiles; deleteFiles = emptyList(); model.deleteFiles(selected)
    }
    deleteFolder?.let { folder -> ConfirmDialog("Переместить папку в корзину?", "Папка «${folder.name}» и файлы внутри будут перемещены в корзину.", "В корзину", { deleteFolder = null }) { deleteFolder = null; model.deleteFolder(folder) } }
    revokeLink?.let { link -> ConfirmDialog("Закрыть доступ по ссылке?", "Люди с этой ссылкой больше не смогут скачать файл.", "Закрыть доступ", { revokeLink = null }) { revokeLink = null; model.revokeLink(link) } }
    if (logout) ConfirmDialog("Выйти из CudBox?", "Сохранённая сессия и каталог будут удалены с телефона. Незавершённые передачи остановятся.", "Выйти", { logout = false }) { logout = false; model.signOut() }
    if (pendingUploads.isNotEmpty()) ConfirmDialog("Файлы уже есть на диске", "Совпадений: $overwriteCount. Загруженные файлы станут новыми версиями. Прежние версии сохранятся по вашему тарифу.", "Загрузить версии", { pendingUploads = emptyList() }) {
        val files = pendingUploads; pendingUploads = emptyList(); askNotifications(); model.upload(files)
    }
    preview?.let { file -> FilePreview(file, state, { preview = null }, { download(file) }, { model.createLink(file) },
        onStar = { model.star(it) }, onDelete = { deleteFile = it; preview = null }) }
}

@Composable
private fun ConfirmDialog(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(action, color = CudColors.Error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}
