package app.cudbox.android

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.cudbox.android.data.*
import coil.imageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.UUID

enum class AppTab(val title: String) { Overview("Обзор"), Files("Файлы"), Photos("Фото"), Links("Общие ссылки"), Profile("Профиль") }
enum class FileFilter(val title: String) {
    All("Все файлы"), Starred("Избранное"), Documents("Документы"), Images("Фото"), Videos("Видео"), Audio("Аудио"), Archives("Архивы"),
}
enum class FileSort(val title: String) { Recent("Сначала новые"), Name("По названию"), Size("По размеру") }
enum class SettingsPage(val title: String, val parent: SettingsPage?) {
    Main("Настройки", null),
    Account("Аккаунт", Main),
    Appearance("Оформление", Main), Transfers("Передачи", Main), Sync("Синхронизация", Main),
    Spaces("Пространства", Main), Space("Настройки пространства", Spaces), Members("Участники", Space),
    Storage("Распределение места", Main),
    Password("Пароль", Account),
    Cache("Кэш и хранилище", Main), About("О приложении", Main),
}

data class TransferItem(
    val id: UUID,
    val name: String,
    val state: WorkInfo.State,
    val progress: Int,
    val error: String? = null,
)

data class AppState(
    val initializing: Boolean = true,
    val session: AuthSession? = null,
    val account: Account? = null,
    val files: List<CloudFile> = emptyList(),
    val links: List<CloudLink> = emptyList(),
    val trash: List<CloudFile> = emptyList(),
    val tab: AppTab = AppTab.Overview,
    val prefix: String = "",
    val query: String = "",
    val filter: FileFilter = FileFilter.All,
    val sort: FileSort = FileSort.Recent,
    val grid: Boolean = false,
    val loading: Boolean = false,
    val linksLoading: Boolean = false,
    val trashLoading: Boolean = false,
    val linksLoaded: Boolean = false,
    val trashLoaded: Boolean = false,
    val busy: Boolean = false,
    val offline: Boolean = false,
    val savedAt: String? = null,
    val error: String? = null,
    val linksError: String? = null,
    val trashError: String? = null,
    val authError: String? = null,
    val showTrash: Boolean = false,
    val incoming: List<Uri> = emptyList(),
    val transfers: List<TransferItem> = emptyList(),
    val settings: SettingsPage? = null,
    val spaces: List<Workspace> = emptyList(),
    val members: MembersResponse? = null,
    val storageBag: StorageBag? = null,
    val spaceAccess: SpaceAccess? = null,
    val settingsLoading: Boolean = false,
    val settingsError: String? = null,
    val providers: List<LoginProvider> = emptyList(),
    val browserLogin: Boolean = false,
    val searchOpen: Boolean = false,
    val selected: Set<String> = emptySet(),
    val sync: SyncSettings = SyncSettings(),
)

sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data class ShareLink(val url: String, val title: String) : UiEvent
    data class OpenLogin(val url: String, val provider: String) : UiEvent
    data class OpenProviderLink(val url: String, val provider: String) : UiEvent
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CudBoxApplication
    private val workManager = WorkManager.getInstance(application)
    private val mutableState = MutableStateFlow(AppState())
    val state = mutableState.asStateFlow()
    private val eventChannel = Channel<UiEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()
    val preferences = app.preferences.values
    private var refreshJob: Job? = null
    private var actionJob: Job? = null
    private var extrasJob: Job? = null
    private var switchJob: Job? = null
    private var settingsJob: Job? = null
    private var browserJob: Job? = null
    private var loginListener: BrowserLogin? = null
    private val dismissedTransfers = mutableSetOf<UUID>()
    private var lastWorkStates = emptyMap<UUID, WorkInfo.State>()
    var pendingDownload: CloudFile? = null

    init {
        viewModelScope.launch {
            app.sync.values.collect { settings -> mutableState.update { it.copy(sync = settings) } }
        }
        viewModelScope.launch {
            val session = withContext(Dispatchers.IO) { app.store.session() }
            val cache = session?.let { withContext(Dispatchers.IO) { app.store.catalog(it) } }
            val sync = session?.let { app.sync.bind(it.userId, it.workspaceId, cache?.account?.disk?.slug ?: "disk") } ?: app.sync.values.value
            mutableState.update { it.copy(initializing = false, session = session, account = cache?.account,
                files = cache?.files.orEmpty(), savedAt = cache?.savedAt, offline = cache != null,
                grid = preferences.value.grid, sync = sync, tab = startTab()) }
            if (session != null) { SyncScheduler.apply(app, sync); refresh() }
        }
        viewModelScope.launch {
            runCatching { app.api.providers() }.onSuccess { providers -> mutableState.update { it.copy(providers = providers) } }
        }
        viewModelScope.launch {
            workManager.getWorkInfosByTagFlow(TransferWorker.TAG).collect { work ->
                val session = state.value.session
                val ours = if (session == null) emptyList() else work.filter { TransferWorker.sessionTag(session) in it.tags }
                val newlyUploaded = ours.any { it.state == WorkInfo.State.SUCCEEDED && lastWorkStates[it.id] in setOf(WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED) }
                lastWorkStates = ours.associate { it.id to it.state }
                mutableState.update { old -> old.copy(transfers = ours.filter { it.id !in dismissedTransfers }.sortedBy { it.state.isFinished }.take(12).map {
                    TransferItem(it.id, it.progress.getString(TransferWorker.NAME) ?: it.outputData.getString(TransferWorker.NAME) ?: "Передача файла",
                        it.state, it.progress.getInt(TransferWorker.PROGRESS, 0), it.outputData.getString(TransferWorker.ERROR))
                }) }
                if (newlyUploaded) refresh()
            }
        }
    }

    fun signIn(email: String, password: String, register: Boolean) {
        if (state.value.busy) return
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
            mutableState.update { it.copy(authError = "Введите адрес электронной почты") }; return
        }
        if (password.length < (if (register) 8 else 6) || (register && password.none(Char::isDigit))) {
            mutableState.update { it.copy(authError = if (register) "Нужно минимум 8 символов и хотя бы одна цифра" else "Проверьте пароль") }; return
        }
        actionJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, authError = null) }
            try {
                val response = app.api.login(email, password, register)
                require(response.token.isNotBlank() && response.user.id.isNotBlank())
                val session = AuthSession(response.token, response.user.id)
                withContext(Dispatchers.IO) { app.store.clear(); app.store.saveSession(session) }
                mutableState.update { AppState(initializing = false, session = session, incoming = it.incoming,
                    grid = preferences.value.grid, tab = startTab()) }
                refresh()
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { mutableState.update { it.copy(busy = false, authError = authFailure(error)) } }
        }
    }

    fun forgotPassword(email: String) {
        if (state.value.busy) return
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
            mutableState.update { it.copy(authError = "Сначала введите почту аккаунта") }; return
        }
        actionJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, authError = null) }
            try {
                app.api.forgotPassword(email)
                eventChannel.send(UiEvent.Message("Если такой аккаунт есть, письмо для восстановления уже в пути"))
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { mutableState.update { it.copy(authError = failureMessage(error)) } }
            finally { mutableState.update { it.copy(busy = false) } }
        }
    }

    fun clearAuthError() { mutableState.update { it.copy(authError = null) } }

    fun browserSignIn(provider: String) {
        if (state.value.busy || state.value.browserLogin) return
        browserJob = viewModelScope.launch {
            mutableState.update { it.copy(browserLogin = true, authError = null) }
            try {
                val listener = withContext(Dispatchers.IO) { BrowserLogin() }.also { loginListener = it }
                eventChannel.send(UiEvent.OpenLogin(listener.browserUrl(), provider))
                val token = listener.receiveToken()
                val account = app.api.account(AuthSession(token, ""))
                require(account.user.id.isNotBlank())
                val session = AuthSession(token, account.user.id, account.workspace.id)
                withContext(Dispatchers.IO) { app.store.clear(); app.store.saveSession(session) }
                mutableState.update { AppState(initializing = false, session = session, account = account,
                    incoming = it.incoming, grid = preferences.value.grid, tab = startTab()) }
                refresh()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: LoginCancelled) { }
            catch (error: Exception) { mutableState.update { it.copy(authError = authFailure(error)) } }
            finally { loginListener?.close(); loginListener = null; mutableState.update { it.copy(browserLogin = false) } }
        }
    }

    fun cancelBrowserLogin() { browserJob?.cancel(); loginListener?.close(); loginListener = null; mutableState.update { it.copy(browserLogin = false) } }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) { app.preferences.update(transform) }

    fun refresh() {
        val initial = state.value.session ?: return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            var session = initial
            mutableState.update { it.copy(loading = true, error = null) }
            try {
                val account = app.api.account(session)
                if (!current(session)) return@launch
                require(account.user.id == session.userId) { "Аккаунт изменился. Войдите снова." }
                if (session.workspaceId.isEmpty()) {
                    session = session.copy(workspaceId = account.workspace.id)
                    withContext(Dispatchers.IO) { app.store.saveSession(session) }
                }
                val sync = app.sync.bind(session.userId, session.workspaceId, account.disk.slug)
                if (state.value.sync != sync) SyncScheduler.apply(app, sync)
                mutableState.update { it.copy(session = session, account = account, sync = sync) }
                val catalog = linkedMapOf<String, CloudFile>()
                var offset = 0
                do {
                    val page = app.api.files(session, offset)
                    if (!current(session)) return@launch
                    val before = catalog.size
                    page.files.forEach { catalog[it.id] = it }
                    if (page.hasMore && catalog.size == before) throw IllegalStateException("Pagination did not advance")
                    offset += page.files.size
                    if (state.value.files.isEmpty()) mutableState.update { it.copy(files = catalog.values.toList()) }
                } while (page.hasMore)
                val now = Instant.now().toString()
                val files = catalog.values.toList()
                if (!current(session)) return@launch
                withContext(Dispatchers.IO) { app.store.saveCatalog(CatalogSnapshot(session.userId, session.workspaceId, account, files, now), session.generation) }
                mutableState.update { it.copy(files = files, selected = it.selected.intersect(files.map { f -> f.id }.toSet()), loading = false, offline = false, savedAt = now, error = null) }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (!current(session)) return@launch
                if (error is ApiFailure && error.status == 401) expireSession()
                else mutableState.update { it.copy(loading = false, offline = it.savedAt != null, error = failureMessage(error)) }
            }
        }
    }

    fun setTab(tab: AppTab) {
        mutableState.update { it.copy(tab = tab, showTrash = false, query = "", settings = null, selected = emptySet(), searchOpen = false, filter = FileFilter.All) }
        if (tab == AppTab.Links && !state.value.linksLoaded) loadLinks()
    }
    fun navigate(prefix: String) { mutableState.update { it.copy(tab = AppTab.Files, prefix = prefix, query = "", filter = FileFilter.All, selected = emptySet(), searchOpen = false) } }
    fun setQuery(query: String) { mutableState.update { it.copy(query = query) } }
    fun setFilter(filter: FileFilter) { mutableState.update { it.copy(tab = AppTab.Files, prefix = "", query = "", filter = filter, selected = emptySet(), searchOpen = false) } }
    fun openSearch() { mutableState.update { it.copy(searchOpen = true, selected = emptySet()) } }
    fun closeSearch() { mutableState.update { it.copy(searchOpen = false, query = "") } }
    fun select(file: CloudFile) {
        if (state.value.busy) return
        mutableState.update { it.copy(selected = if (file.id in it.selected) it.selected - file.id else it.selected + file.id) }
    }
    fun selectAll(files: List<CloudFile>) { mutableState.update { it.copy(selected = files.filterNot { f -> f.isMarker }.map { f -> f.id }.toSet()) } }
    fun clearSelection() { mutableState.update { it.copy(selected = emptySet()) } }
    fun back() {
        val snapshot = state.value
        when {
            snapshot.selected.isNotEmpty() -> clearSelection()
            snapshot.searchOpen || snapshot.query.isNotEmpty() -> closeSearch()
            snapshot.settings != null -> closeSettings()
            snapshot.showTrash -> closeTrash()
            snapshot.tab == AppTab.Files && snapshot.filter != FileFilter.All -> { setFilter(FileFilter.All); setTab(AppTab.Overview) }
            snapshot.tab == AppTab.Files && snapshot.prefix.isNotEmpty() -> navigate(snapshot.prefix.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" })
            else -> setTab(AppTab.Overview)
        }
    }
    fun setSort(sort: FileSort) { mutableState.update { it.copy(sort = sort) } }
    fun toggleGrid() {
        val grid = !state.value.grid
        app.preferences.update { it.copy(grid = grid) }
        mutableState.update { it.copy(grid = grid) }
    }

    fun switchWorkspace(workspace: Workspace) {
        val session = state.value.session ?: return
        if (state.value.busy || workspace.id == session.workspaceId) return
        refreshJob?.cancel(); extrasJob?.cancel(); settingsJob?.cancel()
        val spaces = state.value.spaces.ifEmpty { state.value.account?.workspaces.orEmpty() }
        mutableState.update { it.copy(busy = true) }
        switchJob = viewModelScope.launch {
            try {
                val switched = session.copy(workspaceId = workspace.id)
                withContext(Dispatchers.IO) { app.store.saveSession(switched) }
                val cache = withContext(Dispatchers.IO) { app.store.catalog(switched) }
                val interimAccount = state.value.account?.copy(workspace = workspace, usage = Usage(workspace.usage))
                mutableState.update { it.copy(session = switched, account = cache?.account ?: interimAccount, files = cache?.files.orEmpty(),
                    links = emptyList(), trash = emptyList(), prefix = "", query = "", showTrash = false,
                    linksLoaded = false, trashLoaded = false, error = null, linksError = null, trashError = null,
                    offline = cache != null, savedAt = cache?.savedAt, tab = AppTab.Files, busy = false,
                    settings = null, members = null, spaceAccess = null, settingsError = null, settingsLoading = false, spaces = spaces,
                    filter = FileFilter.All, selected = emptySet(), searchOpen = false) }
                refresh()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.update { it.copy(busy = false) }
                eventChannel.send(UiEvent.Message(failureMessage(error)))
            }
        }
    }

    fun loadLinks() {
        val session = state.value.session ?: return
        extrasJob?.cancel()
        extrasJob = viewModelScope.launch {
            mutableState.update { it.copy(linksLoading = true, linksError = null) }
            try {
                val links = app.api.links(session).shares
                if (current(session)) mutableState.update { it.copy(links = links, linksLoading = false, linksLoaded = true) }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (current(session)) mutableState.update { it.copy(linksLoading = false, linksError = failureMessage(error)) }
            }
        }
    }

    fun openTrash() {
        mutableState.update { it.copy(showTrash = true) }
        loadTrash()
    }
    fun closeTrash() { mutableState.update { it.copy(showTrash = false) } }
    fun loadTrash() {
        val session = state.value.session ?: return
        extrasJob?.cancel()
        extrasJob = viewModelScope.launch {
            mutableState.update { it.copy(trashLoading = true, trashError = null) }
            try {
                val files = app.api.trash(session).files
                if (current(session)) mutableState.update { it.copy(trash = files, trashLoading = false, trashLoaded = true) }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (current(session)) mutableState.update { it.copy(trashLoading = false, trashError = failureMessage(error)) }
            }
        }
    }

    fun star(file: CloudFile) = action("Избранное обновлено") { app.api.star(it, file); refresh() }
    fun rename(file: CloudFile, name: String) = action("Файл переименован") { app.api.rename(it, file, name); refresh() }
    fun delete(file: CloudFile) = action("Файл перемещён в корзину") { app.api.delete(it, file); refresh() }
    fun restore(file: CloudFile) = action("Файл восстановлен") { app.api.restore(it, file); loadTrash(); refresh() }
    fun createFolder(name: String) {
        val account = state.value.account ?: return
        val target = currentUploadLocation(state.value, account.disk.slug)
        action("Папка создана") { app.api.createFolder(it, target.project, target.prefix, name); refresh() }
    }
    fun createLink(file: CloudFile) = action(null) {
        val link = app.api.share(it, file)
        if (Uri.parse(link.url).scheme !in setOf("https", "http")) throw IllegalArgumentException("Сервер вернул некорректную ссылку")
        eventChannel.send(UiEvent.ShareLink(link.url, file.name))
        if (state.value.tab == AppTab.Links) loadLinks()
    }
    fun revokeLink(link: CloudLink) = action("Ссылка закрыта") { app.api.revokeLink(it, link); loadLinks() }
    fun verifyEmail() = action("Письмо для подтверждения отправлено") { app.api.verifyEmail(it) }
    fun renameProfile(name: String) = action("Имя сохранено") { app.api.renameProfile(it, name); refresh() }

    fun linkProvider(provider: String) = action(null) {
        val url = app.api.linkIdentity(it, provider)
        eventChannel.send(UiEvent.OpenProviderLink(url, provider))
    }

    fun unlinkProvider(provider: String) = action("Способ входа отвязан") {
        app.api.unlinkIdentity(it, provider)
        mutableState.update { current ->
            current.copy(account = current.account?.let { account ->
                account.copy(user = account.user.copy(providers = account.user.providers - provider))
            })
        }
    }

    fun updateSync(transform: (SyncSettings) -> SyncSettings) {
        val next = app.sync.update(transform)
        mutableState.update { it.copy(sync = next) }
        SyncScheduler.apply(app, next)
    }

    fun setSyncEnabled(enabled: Boolean) {
        val account = state.value.account ?: return
        val session = state.value.session
        val next = app.sync.update {
            it.copy(enabled = enabled, userId = session?.userId ?: it.userId,
                workspaceId = session?.workspaceId ?: it.workspaceId, project = account.disk.slug)
        }
        mutableState.update { it.copy(sync = next) }
        SyncScheduler.apply(app, next)
        if (enabled) SyncScheduler.now(app, next)
    }

    fun setPhotoSync(enabled: Boolean) {
        val account = state.value.account
        val next = app.sync.update {
            it.copy(photos = enabled, photoError = if (enabled) null else it.photoError,
                project = account?.disk?.slug ?: it.project)
        }
        mutableState.update { it.copy(sync = next) }
        SyncScheduler.apply(app, next)
        if (enabled) SyncScheduler.now(app, next)
    }

    fun photoPermissionDenied() {
        updateSync { it.copy(photos = false, photoError = "Разрешите доступ к фотографиям в настройках телефона") }
        viewModelScope.launch { eventChannel.send(UiEvent.Message("Без доступа к галерее синхронизация фото невозможна")) }
    }

    fun addSyncFolder(uri: Uri) {
        val account = state.value.account ?: return
        val session = state.value.session
        runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = syncFolderName(app, uri)
        var cloudName = name
        var number = 2
        val taken = state.value.sync.folders.map { it.name.lowercase() }.toSet()
        while (cloudName.lowercase() in taken) cloudName = "$name (${number++})"
        val folder = SyncFolder(uri.toString(), cloudName, account.disk.slug, "Синхронизация/${syncLeaf(cloudName)}")
        val next = app.sync.update { current ->
            if (current.folders.any { it.uri == folder.uri }) current
            else current.copy(enabled = true, userId = session?.userId ?: current.userId,
                workspaceId = session?.workspaceId ?: current.workspaceId, project = account.disk.slug,
                folders = current.folders + folder)
        }
        mutableState.update { it.copy(sync = next) }
        SyncScheduler.apply(app, next)
        SyncScheduler.now(app, next)
        viewModelScope.launch { eventChannel.send(UiEvent.Message("Папка «$cloudName» добавлена в синхронизацию")) }
    }

    fun removeSyncFolder(folder: SyncFolder) {
        runCatching {
            app.contentResolver.releasePersistableUriPermission(Uri.parse(folder.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        updateSync { it.copy(folders = it.folders.filterNot { item -> item.uri == folder.uri }) }
    }

    fun setSyncFolderEnabled(folder: SyncFolder, enabled: Boolean) {
        updateSync { current -> current.copy(folders = current.folders.map { if (it.uri == folder.uri) it.copy(enabled = enabled) else it }) }
        if (enabled) SyncScheduler.now(app, state.value.sync)
    }

    fun syncNow() {
        val sync = state.value.sync
        if (!sync.photos && sync.folders.none { it.enabled }) {
            viewModelScope.launch { eventChannel.send(UiEvent.Message("Сначала выберите фотографии или папку")) }
            return
        }
        SyncScheduler.now(app, sync)
        viewModelScope.launch { eventChannel.send(UiEvent.Message("Синхронизация запущена")) }
    }

    fun openSettings(page: SettingsPage = SettingsPage.Main) {
        mutableState.update { it.copy(settings = page, settingsError = null, searchOpen = false, query = "", selected = emptySet()) }
        loadSettings()
    }
    fun closeSettings() {
        val next = state.value.settings?.parent
        settingsJob?.cancel()
        mutableState.update { it.copy(settings = next, settingsLoading = false, settingsError = null) }
        if (next != null) loadSettings()
    }
    fun loadSettings() {
        val session = state.value.session ?: return
        val page = state.value.settings
        if (page !in setOf(SettingsPage.Spaces, SettingsPage.Members, SettingsPage.Space, SettingsPage.Storage)) return
        settingsJob?.cancel()
        settingsJob = viewModelScope.launch {
            mutableState.update { it.copy(settingsLoading = true, settingsError = null) }
            try {
                when (page) {
                    SettingsPage.Spaces -> {
                        val spaces = app.api.spaces(session)
                        if (current(session)) mutableState.update { it.copy(spaces = spaces) }
                    }
                    SettingsPage.Members -> {
                        val members = app.api.members(session)
                        if (current(session)) mutableState.update { it.copy(members = members) }
                    }
                    SettingsPage.Storage -> {
                        val bag = app.api.storageBag(session)
                        if (current(session)) mutableState.update { it.copy(storageBag = bag) }
                    }
                    SettingsPage.Space -> if (state.value.account?.workspace?.can("member.read") == true && state.value.account?.workspace?.kind != "personal") {
                        val access = app.api.spaceAccess(session)
                        if (current(session)) mutableState.update { it.copy(spaceAccess = access) }
                    }
                    else -> Unit
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { if (current(session)) mutableState.update { it.copy(settingsError = failureMessage(error)) } }
            finally { if (current(session)) mutableState.update { it.copy(settingsLoading = false) } }
        }
    }
    fun clearSettingsError() { mutableState.update { it.copy(settingsError = null) } }
    fun createSpace(name: String, description: String, accentHue: Int? = null) = action("Пространство создано") {
        val created = app.api.createSpace(it, name, description, accentHue)
        mutableState.update { s -> s.copy(spaces = s.spaces + created) }
        refresh(); loadSettings()
    }
    fun joinSpace(code: String) = action("Вы присоединились к пространству") { app.api.joinSpace(it, code); refresh(); loadSettings() }
    fun updateSpace(name: String, description: String, accentHue: Int? = null) = action("Пространство обновлено") {
        app.api.updateSpace(it, name, description, accentHue); refresh(); loadSettings()
    }
    fun inviteMember(email: String, role: String) = action("Участник добавлен") { app.api.inviteMember(it, email, role); loadSettings() }
    fun changeMember(member: SpaceMember, role: String) = action("Роль изменена") { app.api.changeMember(it, member.userId, role); loadSettings() }
    fun removeMember(member: SpaceMember) = action("Участник удалён") { app.api.removeMember(it, member.userId); loadSettings() }
    fun transferOwnership(member: SpaceMember) = action("Пространство передано") { app.api.transferOwnership(it, member.userId); refresh(); loadSettings() }
    fun allocateStorage(workspaceId: String, bytes: Long) = action("Место распределено") { app.api.allocateStorage(it, workspaceId, bytes); refresh(); loadSettings() }
    fun setSpaceAccess(open: Boolean) = action(if (open) "Вход по ссылке открыт" else "Вход по ссылке закрыт") {
        val access = app.api.setSpaceAccess(it, open)
        mutableState.update { s -> s.copy(spaceAccess = access) }
    }
    fun changePassword(current: String, next: String) = action("Пароль изменён") {
        app.api.changePassword(it, current, next)
        mutableState.update { s -> s.copy(account = s.account?.let { account -> account.copy(user = account.user.copy(hasPassword = true)) }) }
    }
    fun relocate(file: CloudFile, into: String, copy: Boolean) = action(if (copy) "Файл скопирован" else "Файл перемещён") {
        val result = app.api.relocate(it, listOf(file.path), into, copy)
        if (result.skipped.isNotEmpty()) throw IllegalArgumentException("В папке уже есть файл с таким названием")
        refresh()
    }
    fun relocateFiles(files: List<CloudFile>, into: String, copy: Boolean) = action(null) {
        require(files.isNotEmpty() && files.size <= if (copy) 200 else 500) { "Выберите не больше ${if (copy) 200 else 500} файлов за один раз" }
        val result = app.api.relocate(it, files.map { f -> f.path }, into, copy)
        val count = if (copy) result.copied else result.moved
        mutableState.update { s -> s.copy(selected = files.filter { f -> f.path in result.skipped }.map { f -> f.id }.toSet()) }
        refresh()
        eventChannel.send(UiEvent.Message("${if (copy) "Скопировано" else "Перемещено"}: $count" + if (result.skipped.isEmpty()) "" else ". Пропущено: ${result.skipped.size}; проверьте совпадающие названия"))
    }
    fun deleteFiles(files: List<CloudFile>) = action(null) { session ->
        var removed = 0
        try {
            for (file in files) {
                app.api.delete(session, file)
                removed++
                mutableState.update { it.copy(selected = it.selected - file.id) }
            }
            eventChannel.send(UiEvent.Message("В корзину: $removed"))
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) { eventChannel.send(UiEvent.Message("В корзину: $removed из ${files.size}. ${failureMessage(error)}")) }
        finally { refresh() }
    }
    fun renameFolder(folder: CloudFolder, name: String) = action("Папка переименована") { app.api.renameFolder(it, folder.prefix, name); refresh() }
    fun relocateFolder(folder: CloudFolder, into: String, copy: Boolean) = action(if (copy) "Папка скопирована" else "Папка перемещена") { app.api.moveFolder(it, folder.prefix, into, copy); refresh() }
    fun deleteFolder(folder: CloudFolder) = action("Папка перемещена в корзину") { app.api.deleteFolder(it, folder.prefix); refresh() }

    fun acceptIncoming(uris: List<Uri>) {
        mutableState.update { it.copy(incoming = (it.incoming + uris.filter { uri -> uri.scheme == "content" }).distinct().take(100)) }
    }
    fun clearIncoming() { mutableState.update { it.copy(incoming = emptyList()) } }

    suspend fun uploadConflicts(uris: List<Uri>): Int {
        val snapshot = state.value
        val account = snapshot.account ?: return 0
        val target = currentUploadLocation(snapshot, account.disk.slug)
        return withContext(Dispatchers.IO) {
            uris.count { uri ->
                val name = documentInfo(app, uri).name
                snapshot.files.any { it.projectSlug == target.project && it.path == "${target.prefix}$name" }
            }
        }
    }

    fun upload(uris: List<Uri>) {
        if (state.value.busy) return
        val session = state.value.session ?: return
        val account = state.value.account ?: return
        val target = currentUploadLocation(state.value, account.disk.slug)
        actionJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, incoming = emptyList()) }
            var queued = 0
            try {
                for (uri in uris.take(100)) {
                    if (!current(session)) break
                    val request = withContext(Dispatchers.IO) {
                        val info = documentInfo(app, uri)
                        require(account.plan.maxFileBytes <= 0 || info.size <= account.plan.maxFileBytes) { "«${info.name}» превышает размер файла по тарифу" }
                        val source = durableSource(uri)
                        OneTimeWorkRequestBuilder<TransferWorker>()
                            .setInputData(workDataOf(TransferWorker.URI to source.toString(), TransferWorker.USER to session.userId,
                                TransferWorker.GENERATION to session.generation, TransferWorker.WORKSPACE to session.workspaceId,
                                TransferWorker.PROJECT to target.project, TransferWorker.PATH to "${target.prefix}${info.name}",
                                TransferWorker.NAME to info.name, TransferWorker.SIZE to if (source.scheme == "file") File(requireNotNull(source.path)).length() else info.size,
                                TransferWorker.MIME to info.mime, TransferWorker.DIRECTION to "upload"))
                            .setConstraints(transferConstraints())
                            .addTag(TransferWorker.TAG).addTag(TransferWorker.sessionTag(session)).build()
                    }
                    if (!current(session)) break
                    workManager.enqueue(request)
                    queued++
                }
                if (queued > 0) eventChannel.send(UiEvent.Message("Файлы добавлены в очередь: $queued"))
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { eventChannel.send(UiEvent.Message(failureMessage(error))) }
            finally { mutableState.update { it.copy(busy = false) } }
        }
    }

    fun download(file: CloudFile, destination: Uri) {
        val session = state.value.session ?: return
        runCatching { app.contentResolver.takePersistableUriPermission(destination, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        workManager.enqueue(OneTimeWorkRequestBuilder<TransferWorker>()
            .setInputData(workDataOf(TransferWorker.URI to destination.toString(), TransferWorker.USER to session.userId,
                TransferWorker.GENERATION to session.generation, TransferWorker.WORKSPACE to session.workspaceId,
                TransferWorker.PROJECT to file.projectSlug, TransferWorker.PATH to file.path, TransferWorker.NAME to file.name,
                TransferWorker.SIZE to file.sizeBytes, TransferWorker.SHA256 to file.sha256, TransferWorker.DIRECTION to "download"))
            .setConstraints(transferConstraints())
            .addTag(TransferWorker.TAG).addTag(TransferWorker.sessionTag(session)).build())
        viewModelScope.launch { eventChannel.send(UiEvent.Message("Скачивание добавлено в очередь")) }
    }

    fun cancelTransfer(id: UUID) { workManager.cancelWorkById(id) }
    fun dismissTransfer(id: UUID) {
        dismissedTransfers += id
        mutableState.update { it.copy(transfers = it.transfers.filterNot { transfer -> transfer.id == id }) }
    }

    fun signOut() {
        val session = state.value.session ?: return
        refreshJob?.cancel(); actionJob?.cancel(); extrasJob?.cancel(); switchJob?.cancel(); settingsJob?.cancel(); cancelBrowserLogin()
        workManager.cancelAllWorkByTag(TransferWorker.sessionTag(session))
        workManager.cancelUniqueWork(SyncScheduler.PERIODIC_WORK)
        workManager.cancelUniqueWork(SyncScheduler.MANUAL_WORK)
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.store.clear() }
            app.imageLoader.memoryCache?.clear()
            dismissedTransfers.clear(); lastWorkStates = emptyMap(); pendingDownload = null
            mutableState.value = AppState(initializing = false, sync = app.sync.values.value)
            runCatching { app.api.logout(session) }
        }
    }

    private fun action(message: String?, block: suspend (AuthSession) -> Unit) {
        val session = state.value.session ?: return
        if (state.value.busy) return
        actionJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true) }
            try {
                block(session)
                if (message != null && current(session)) eventChannel.send(UiEvent.Message(message))
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (current(session)) {
                    if (error is ApiFailure && error.status == 401) expireSession()
                    else eventChannel.send(UiEvent.Message(failureMessage(error)))
                }
            } finally { if (current(session)) mutableState.update { it.copy(busy = false) } }
        }
    }

    private fun startTab(): AppTab = when (preferences.value.startTab) {
        StartTab.Files -> AppTab.Files
        StartTab.Photos -> AppTab.Photos
        StartTab.Overview -> AppTab.Overview
    }

    private fun current(session: AuthSession): Boolean = state.value.session?.let {
        it.generation == session.generation && (session.workspaceId.isBlank() || session.workspaceId == it.workspaceId)
    } == true

    private fun transferConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(if (preferences.value.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()

    override fun onCleared() { loginListener?.close(); super.onCleared() }

    private suspend fun expireSession() {
        val session = state.value.session ?: return
        workManager.cancelAllWorkByTag(TransferWorker.sessionTag(session))
        workManager.cancelUniqueWork(SyncScheduler.PERIODIC_WORK)
        workManager.cancelUniqueWork(SyncScheduler.MANUAL_WORK)
        extrasJob?.cancel()
        withContext(Dispatchers.IO) { app.store.clear() }
        app.imageLoader.memoryCache?.clear()
        mutableState.value = AppState(initializing = false, authError = "Сессия закончилась. Войдите снова.", sync = app.sync.values.value)
    }

    private suspend fun durableSource(uri: Uri): Uri = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Выберите файл через системное окно" }
        val persisted = runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        if (persisted) return@withContext uri
        val directory = File(app.cacheDir, "shared-uploads").apply { mkdirs() }
        val staged = File(directory, UUID.randomUUID().toString())
        try {
            app.contentResolver.openInputStream(uri)?.use { input ->
                staged.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw java.io.IOException("Cannot read incoming document")
            Uri.fromFile(staged)
        } catch (error: Throwable) { staged.delete(); throw error }
    }

    private fun authFailure(error: Exception): String = if (error is ApiFailure && error.status == 401)
        "Неверная почта или пароль" else failureMessage(error)
}
