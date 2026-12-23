package app.cudbox.android.ui

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.cudbox.android.*
import app.cudbox.android.data.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MobileUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `files and folders share a readable list with no shelf or floating button`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState(), HomeActions()) } }
        compose.onNodeWithText("Документы").assertIsDisplayed()
        compose.onNodeWithText("Билеты в отпуск.pdf").assertIsDisplayed()
        compose.onNodeWithText("Идеи для проекта.docx").assertIsDisplayed()
        compose.onNodeWithContentDescription("Добавить файлы или папку").assertIsDisplayed().assertHasClickAction()
        compose.onAllNodes(hasScrollToIndexAction()).assertCountEquals(1)
        screenshot("phone-files")
    }

    @Test fun `overview categories and spaces have working destinations`() {
        var destination: AppTab? = null
        var category: FileFilter? = null
        var spaces = false
        var syncPage: SettingsPage? = null
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(tab = AppTab.Overview), HomeActions(
            tab = { destination = it }, filter = { category = it }, workspaces = { spaces = true }, settings = { syncPage = it },
        )) } }
        compose.onNodeWithText("Документы").performClick()
        assertEquals(FileFilter.Documents, category)
        compose.onNodeWithText("Фото").performClick()
        assertEquals(AppTab.Photos, destination)
        compose.onNodeWithText("Личное пространство").performClick()
        assertTrue(spaces)
        compose.onNodeWithText("Синхронизация").performScrollTo().performClick()
        assertEquals(SettingsPage.Sync, syncPage)
        compose.onNodeWithContentDescription("Поиск").assertIsDisplayed()
        compose.onNodeWithContentDescription("Добавить файлы или папку").assertIsDisplayed()
        screenshot("phone-overview")
    }

    @Test fun `primary navigation contains three consistent destinations`() {
        var selected: AppTab? = null
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState(), HomeActions(tab = { selected = it })) } }
        compose.onNodeWithTag("nav-Overview").performClick(); assertEquals(AppTab.Overview, selected)
        compose.onNodeWithTag("nav-Profile").performClick(); assertEquals(AppTab.Profile, selected)
        compose.onNodeWithTag("nav-Files").performClick(); assertEquals(AppTab.Files, selected)
    }

    @Test fun `long press selects files and reveals contextual actions`() {
        val state = mutableStateOf(fixtureState())
        var copied: Set<String> = emptySet()
        compose.setContent { CudBoxTheme { HomeScreen(state.value, HomeActions(
            select = { file -> state.value = state.value.copy(selected = if (file.id in state.value.selected) state.value.selected - file.id else state.value.selected + file.id) },
            clearSelection = { state.value = state.value.copy(selected = emptySet()) },
            copySelected = { copied = state.value.selected },
        )) } }
        compose.onNodeWithText("Билеты в отпуск.pdf").performTouchInput { longClick() }
        compose.onNodeWithText("На берегу.jpg").performClick()
        compose.onNodeWithText("Выбрано: 2").assertIsDisplayed()
        compose.onNodeWithText("Копировать").performClick()
        assertEquals(setOf("f1", "f2"), copied)
        compose.onNodeWithText("Перенести").assertIsDisplayed()
        compose.onNodeWithText("Удалить").assertIsDisplayed()
        compose.onNodeWithTag("nav-Overview").assertDoesNotExist()
        screenshot("phone-selection")
        compose.onNodeWithContentDescription("Отменить выбор").performClick()
        compose.onNodeWithTag("nav-Overview").assertIsDisplayed()
    }

    @Test fun `last file stays above bottom navigation and title remains fixed`() {
        val files = (1..45).map { CloudFile("file$it", "Документ $it.pdf", 8000, "application/pdf") }
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(files = files), HomeActions()) } }
        compose.onNodeWithTag("file-list").performScrollToNode(hasText("Документ 45.pdf"))
        val last = compose.onNodeWithText("Документ 45.pdf").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val nav = compose.onNodeWithTag("nav-Overview").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("The bottom navigation must not cover the final row", last.bottom < nav.top)
        compose.onNodeWithContentDescription("Поиск").assertIsDisplayed()
    }

    @Test fun `search finds nested files without scrolling the whole page`() {
        val state = mutableStateOf(fixtureState())
        compose.setContent { CudBoxTheme { HomeScreen(state.value, HomeActions(search = { state.value = state.value.copy(searchOpen = true) },
            query = { state.value = state.value.copy(query = it) })) } }
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.onNodeWithContentDescription("Найти файл").performTextInput("Паспорт")
        compose.onNodeWithText("Паспорт.pdf").assertIsDisplayed()
        compose.onNodeWithText("Билеты в отпуск.pdf").assertDoesNotExist()
        screenshot("phone-search")
    }

    @Test fun `folder navigation has an explicit path and goes to parent`() {
        val state = mutableStateOf(fixtureState())
        compose.setContent { CudBoxTheme { HomeScreen(state.value, HomeActions(navigate = { state.value = state.value.copy(prefix = it) })) } }
        compose.onNodeWithText("Документы").performClick()
        compose.onNodeWithText("Паспорт.pdf").assertIsDisplayed()
        compose.onNodeWithText("Мой диск").performClick()
        assertEquals("", state.value.prefix)
    }

    @Test fun `empty folder has no vertical scrolling`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(files = emptyList()), HomeActions()) } }
        compose.onNodeWithText("Папка пуста").assertIsDisplayed()
        compose.onAllNodes(hasScrollToIndexAction()).assertCountEquals(0)
        compose.onNodeWithText("Загрузить файлы").assertIsDisplayed()
        screenshot("phone-empty")
    }

    @Test fun `dark theme keeps files readable`() {
        compose.setContent { CudBoxTheme(AppPreferences(theme = ThemeChoice.Dark)) { HomeScreen(fixtureState(), HomeActions()) } }
        compose.onNodeWithText("Билеты в отпуск.pdf").assertIsDisplayed()
        screenshot("phone-dark")
    }

    @Test fun `dark overview keeps cards and icons readable`() {
        compose.setContent { CudBoxTheme(AppPreferences(theme = ThemeChoice.Dark)) {
            HomeScreen(fixtureState().copy(tab = AppTab.Overview), HomeActions())
        } }
        compose.onNodeWithText("Документы").assertIsDisplayed()
        compose.onNodeWithText("Недавние").assertIsDisplayed()
        screenshot("phone-overview-dark")
    }

    @Test fun `grid shows folders and files in the same destination`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(grid = true), HomeActions()) } }
        compose.onNodeWithText("Документы").assertIsDisplayed()
        compose.onNodeWithText("Билеты в отпуск.pdf").assertIsDisplayed()
        screenshot("phone-grid")
    }

    @Test fun `appearance switches theme and keeps flat icons as an option`() {
        val preferences = mutableStateOf(AppPreferences())
        compose.setContent { CudBoxTheme(preferences.value) {
            Surface(color = CudColors.Grouped) { Column { Text("Оформление", Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge)
                LazyColumn { item { AppearanceSettings(preferences.value) { preferences.value = it(preferences.value) } } }
            } }
        } }
        compose.onNodeWithText("Тёмная").performClick()
        assertEquals(ThemeChoice.Dark, preferences.value.theme)
        compose.onNodeWithText("Плоские").assertIsDisplayed()
        compose.onNodeWithText("АКЦЕНТ").assertExists()
        compose.onNodeWithText("ИКОНКИ").assertExists()
        compose.onNodeWithText("ЦВЕТ ПАПОК").assertExists()
        compose.onNodeWithText("НАЧАЛЬНЫЙ ЭКРАН").assertExists()
        compose.onAllNodesWithText("Фиолетовый").onFirst().performScrollTo().performClick()
        assertEquals(AccentChoice.Violet, preferences.value.accent)
        screenshot("phone-appearance")
    }

    @Test fun `settings main page groups account app and support`() {
        val account = fixtureState().account!!
        var opened: SettingsPage? = null
        compose.setContent { CudBoxTheme {
            Surface(color = CudColors.Grouped) {
                LazyColumn {
                    item {
                        SettingsMainPage(account.user, account.workspace, AppPreferences(), SyncSettings(), canReadTrash = true,
                            onProfile = {}, onOpen = { opened = it }, onLinks = {}, onTrash = {}, onLegal = {})
                    }
                }
            }
        } }
        compose.onNodeWithText("АККАУНТ").assertIsDisplayed()
        compose.onNodeWithText("Пространства").performClick()
        assertEquals(SettingsPage.Spaces, opened)
        compose.onNodeWithText("Распределение места").assertIsDisplayed()
        compose.onNodeWithText("Кэш и хранилище").assertIsDisplayed()
        compose.onNodeWithText("О приложении").assertIsDisplayed()
        screenshot("phone-settings")
    }

    @Test fun `storage page offers a direct spaces shortcut`() {
        var spaces = false
        val bag = StorageBag(100L * 1024 * 1024 * 1024, 20L * 1024 * 1024 * 1024, 80L * 1024 * 1024 * 1024,
            spaces = listOf(StorageAllocation("s1", "Команда", 20L * 1024 * 1024 * 1024, 6L * 1024 * 1024 * 1024)),
            personal = StorageQuota(12_700_000_000, 80L * 1024 * 1024 * 1024))
        compose.setContent { CudBoxTheme {
            Surface(color = CudColors.Grouped, contentColor = CudColors.Ink) {
                Column { StorageSummary(bag) { spaces = true } }
            }
        } }
        compose.onNodeWithText("Можно выделить: 80 ГБ").assertIsDisplayed()
        compose.onNodeWithText("Пространства").performClick()
        assertTrue(spaces)
        screenshot("phone-storage")
    }

    @Test fun `file menu exposes common commands without opening the file`() {
        var download = false
        compose.setContent { CudBoxTheme { Surface { FileActions(fixtureState().files.first { it.id == "f1" }, fixtureState(), FileCommands(download = { download = true })) } } }
        compose.onNodeWithText("Скачать").performClick(); assertTrue(download)
        compose.onNodeWithText("Выбрать").assertIsDisplayed()
        compose.onNodeWithText("Переместить").assertIsDisplayed()
        screenshot("phone-file-actions")
    }

    @Test fun `email login submits native fields`() {
        var credentials: Pair<String, String>? = null
        compose.setContent { CudBoxTheme { AuthScreen(false, null, { email, password, _ -> credentials = email to password }, {}, {}, {}) } }
        compose.onNodeWithText("Продолжить с почтой").performClick()
        compose.onNodeWithText("Почта").performTextInput("person@example.com")
        compose.onNodeWithText("Пароль").performTextInput("password123")
        compose.onNodeWithText("Войти").assertIsDisplayed().performClick()
        assertEquals("person@example.com" to "password123", credentials)
        screenshot("phone-login")
    }

    @Test fun `provider buttons forward the chosen login method`() {
        var provider: String? = null
        compose.setContent { CudBoxTheme { AuthScreen(false, null, { _, _, _ -> }, {}, {}, {}, onProvider = { provider = it }) } }
        compose.onNodeWithText("Продолжить через Google").performClick(); assertEquals("google", provider)
        compose.onNodeWithText("Продолжить через GitHub").assertIsDisplayed()
        compose.onNodeWithText("Продолжить через Discord").assertIsDisplayed()
        screenshot("phone-login-methods")
    }

    @Test fun `offline copy and retry remain explicit`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(offline = true, error = "Нет связи с CudBox. Проверьте интернет."), HomeActions()) } }
        compose.onNodeWithText("Сохранённая копия", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Повторить").assertIsDisplayed()
    }

    @Test fun `gallery uses dated media groups`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(tab = AppTab.Photos), HomeActions()) } }
        compose.onAllNodesWithText("Фото").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Альбомы").assertIsDisplayed()
        screenshot("phone-photos")
    }

    @Test fun `gallery albums group media by cloud folder`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(tab = AppTab.Photos), HomeActions()) } }
        compose.onNodeWithText("Альбомы").performClick()
        compose.onNodeWithText("Мой диск").assertIsDisplayed()
        screenshot("phone-albums")
    }

    @Test fun `shared links show actual expiry and counts`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(tab = AppTab.Links, links = listOf(
            CloudLink("link", "Документы/Презентация.pdf", "Презентация проекта", url = "https://example.com/s/test", expiresAt = "2026-12-10T12:00:00Z", downloadCount = 3),
        )), HomeActions()) } }
        compose.onNodeWithText("Презентация проекта").assertIsDisplayed()
        compose.onNodeWithText("скачиваний: 3", substring = true).assertIsDisplayed()
        screenshot("phone-links")
    }

    @Test fun `profile groups storage spaces and settings`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState().copy(tab = AppTab.Profile), HomeActions()) } }
        compose.onNodeWithText("Александр").assertIsDisplayed()
        compose.onNodeWithText("Ваше хранилище").assertIsDisplayed()
        compose.onNodeWithText("Оформление").assertIsDisplayed()
        compose.onNodeWithText("Google · GitHub").assertIsDisplayed()
        screenshot("phone-profile")
    }

    @Test fun `account page shows verification password and linked methods`() {
        var unlinked: String? = null
        compose.setContent { CudBoxTheme {
            Surface(color = CudColors.Grouped, contentColor = CudColors.Ink) {
                LazyColumn { item {
                    AccountSettingsPage(fixtureState(), onRename = {}, onVerify = {}, onPassword = {}, onStorage = {},
                        onSpaces = {}, onLink = {}, onUnlink = { unlinked = it }, onLogout = {})
                } }
            }
        } }
        compose.onNodeWithText("Почта подтверждена").assertIsDisplayed()
        compose.onNodeWithText("СПОСОБЫ ВХОДА").assertExists()
        compose.onNodeWithText("Google").assertIsDisplayed()
        compose.onNodeWithText("GitHub").assertIsDisplayed()
        compose.onNodeWithText("Пароль не установлен").assertExists()
        compose.onAllNodesWithText("Отвязать").onFirst().performClick()
        compose.onNodeWithText("Отвязать Google?").assertIsDisplayed()
        compose.onAllNodesWithText("Отвязать").onLast().performClick()
        assertEquals("google", unlinked)
        screenshot("phone-account")
    }

    @Test fun `spaces page shows current role and storage`() {
        val team = Workspace("team", "Команда", kind = "team", role = "admin",
            description = "Общие документы и макеты", accentHue = 265,
            usage = StorageQuota(6L * 1024 * 1024 * 1024, 20L * 1024 * 1024 * 1024),
            plan = Plan("team", "Team", 100L * 1024 * 1024 * 1024))
        var opened = false
        var members = false
        compose.setContent { CudBoxTheme {
            Surface(color = CudColors.Grouped, contentColor = CudColors.Ink) {
                LazyColumn(Modifier.fillMaxSize()) {
                    item { SpacesIntro(2, false, {}, {}) }
                    item { SpaceOverviewCard(team, current = true, busy = false, canMembers = true, canSettings = true,
                        onOpen = { opened = true }, onMembers = { members = true }, onSettings = {}) }
                }
            }
        } }
        compose.onNodeWithText("Ваши пространства").assertIsDisplayed()
        compose.onNodeWithText("Команда").assertIsDisplayed()
        compose.onNodeWithText("Текущее").assertIsDisplayed()
        compose.onNodeWithText("Администратор").assertIsDisplayed()
        compose.onNodeWithText("6 ГБ из 20 ГБ").assertIsDisplayed()
        compose.onNodeWithText("Участники").performClick()
        assertTrue(members)
        assertFalse(opened)
        screenshot("phone-spaces")
    }

    @Test fun `sync settings show photos folders and rules`() {
        val sync = SyncSettings(
            enabled = true, photos = true, photoLastRunAt = 1_765_000_000_000, photoUploaded = 4,
            lastRunAt = 1_765_000_000_000, lastUploaded = 16,
            folders = listOf(SyncFolder("content://tree/camera", "Camera", "disk", "Синхронизация/Camera",
                lastRunAt = 1_765_000_000_000, uploaded = 12)),
        )
        compose.setContent { CudBoxTheme { SyncSettingsPage(sync, SyncActions()) } }
        compose.onNodeWithText("Синхронизация").assertIsDisplayed()
        compose.onNodeWithText("Фотографии").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onNodeWithText("Только безлимитная сеть").assertIsDisplayed()
        compose.onNodeWithText("Синхронизировать сейчас").assertIsDisplayed()
        screenshot("phone-sync")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun `small phone shows files immediately and retains controls`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState(), HomeActions()) } }
        compose.onNodeWithText("Билеты в отпуск.pdf").assertIsDisplayed()
        compose.onNodeWithContentDescription("Добавить файлы или папку").assertIsDisplayed()
        screenshot("phone-small")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun `large system text retains file controls and navigation`() {
        compose.setContent { CompositionLocalProvider(LocalDensity provides Density(2f, 1.5f)) { CudBoxTheme { HomeScreen(fixtureState(), HomeActions()) } } }
        compose.onNodeWithContentDescription("Поиск").assertIsDisplayed()
        compose.onNodeWithText("Профиль").assertIsDisplayed()
        screenshot("phone-large-text")
    }

    @Test @Config(qualifiers = "w800dp-h1100dp-xhdpi")
    fun `tablet puts primary destinations in a rail`() {
        compose.setContent { CudBoxTheme { HomeScreen(fixtureState(), HomeActions()) } }
        compose.onNodeWithText("Документы").assertIsDisplayed()
        compose.onNodeWithContentDescription("Добавить файлы или папку").assertIsDisplayed()
        screenshot("tablet-files")
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val directory = File("build/reports/screenshots").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(directory, "$name.png").path)
    }
}

private fun fixtureState(): AppState {
    val files = listOf(
        CloudFile("folder1", "Документы/Паспорт.pdf", 3_200_000, "application/pdf"),
        CloudFile("folder2", "Поездки/Маршрут.txt", 8_000, "text/plain"),
        CloudFile("folder3", "Работа/Договор.pdf", 2_500_000, "application/pdf"),
        CloudFile("f1", "Билеты в отпуск.pdf", 2_410_000, "application/pdf", createdAt = "2026-12-03T12:00:00Z"),
        CloudFile("f2", "На берегу.jpg", 4_800_000, "image/jpeg", createdAt = "2026-12-02T12:00:00Z", starredAt = "2026-12-03T12:00:00Z"),
        CloudFile("f3", "Идеи для проекта.docx", 245_000, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", createdAt = "2026-12-01T12:00:00Z"),
        CloudFile("f4", "Летний вечер.jpg", 3_600_000, "image/jpeg", createdAt = "2026-12-02T12:00:00Z"),
        CloudFile("f5", "Расходы.xlsx", 128_000, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", createdAt = "2026-11-30T12:00:00Z"),
    )
    val workspace = Workspace("w", "Личное пространство", kind = "personal", role = "owner")
    val account = Account(User("u", "alex@example.com", name = "Александр", emailVerifiedAt = "2026-12-01T12:00:00Z",
        providers = listOf("google", "github"), createdAt = "2026-01-15T12:00:00Z"), workspace, listOf(workspace),
        plan = Plan("free", "Free", 100L * 1024 * 1024 * 1024), usage = Usage(StorageQuota(12_700_000_000, 100L * 1024 * 1024 * 1024)))
    return AppState(initializing = false, tab = AppTab.Files, account = account, files = files)
}
