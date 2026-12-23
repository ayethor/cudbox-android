package app.cudbox.android.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
enum class ThemeChoice(val label: String) { Light("Светлая"), Dark("Тёмная"), System("Как на телефоне") }
@Serializable
enum class AccentChoice(val label: String, val light: Long, val dark: Long) {
    Blue("CudBox", 0xFF1783FF, 0xFF1A88FF),
    Violet("Фиолетовый", 0xFF6D5DF6, 0xFF8B7DFF),
    Teal("Бирюзовый", 0xFF12A594, 0xFF2BC4B0),
    Orange("Тёплый", 0xFFE8833A, 0xFFF39A57),
    Rose("Розовый", 0xFFD94F8A, 0xFFF06CA4),
    Graphite("Графит", 0xFF4B5563, 0xFFA8B0BC),
}
@Serializable
enum class ArtworkPack(val label: String) { Flat("Плоские"), Glass("Объёмные"), Frosted("Матовое стекло"), Outline("Контур") }
@Serializable
enum class FolderTint(val label: String) {
    Amber("Янтарный"), Blue("Синий"), Mint("Мятный"), Violet("Фиолетовый"), Rose("Розовый"), Graphite("Графит")
}
@Serializable
enum class FileDensity(val label: String) { Comfortable("Свободно"), Compact("Компактно") }
@Serializable
enum class StartTab(val label: String) { Overview("Обзор"), Files("Файлы"), Photos("Фото") }

@Serializable
data class AppPreferences(
    val theme: ThemeChoice = ThemeChoice.Light,
    val accent: AccentChoice = AccentChoice.Blue,
    val artwork: ArtworkPack = ArtworkPack.Flat,
    val folderTint: FolderTint = FolderTint.Amber,
    val glassPanels: Boolean = false,
    val animations: Boolean = true,
    val thumbnails: Boolean = true,
    val density: FileDensity = FileDensity.Comfortable,
    val startTab: StartTab = StartTab.Overview,
    val grid: Boolean = false,
    val wifiOnly: Boolean = false,
    val designGeneration: Int = 3,
)

/** Device presentation preferences are independent from the signed-in account. */
class PreferenceStore(context: Context) {
    private val file = context.getSharedPreferences("cudbox.appearance", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(runCatching {
        val raw = file.getString("preferences", null) ?: "{}"
        val decoded = AppJson.decodeFromString<AppPreferences>(raw)
        if (!raw.contains("\"designGeneration\"")) decoded.copy(artwork = ArtworkPack.Flat, glassPanels = false, designGeneration = 3) else decoded
    }.getOrDefault(AppPreferences()))
    val values = mutable.asStateFlow()

    @Synchronized
    fun update(transform: (AppPreferences) -> AppPreferences) {
        val next = transform(mutable.value)
        file.edit().putString("preferences", AppJson.encodeToString(next)).apply()
        mutable.value = next
    }
}
