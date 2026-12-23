package app.cudbox.android.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cudbox.android.R
import app.cudbox.android.data.AppPreferences
import app.cudbox.android.data.ThemeChoice

val LocalAppPreferences = staticCompositionLocalOf { AppPreferences() }
val LocalMotionAllowed = staticCompositionLocalOf { true }
val LocalDarkTheme = staticCompositionLocalOf { false }
val LocalAccent = staticCompositionLocalOf { Color(0xFF1783FF) }

/** The accent is configurable, but CudBox blue remains the default. */
object CudColors {
    val Blue: Color @Composable get() = LocalAccent.current
    val Ink: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFFE7E9ED) else Color(0xFF181A1F)
    val Muted: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF979CA5) else Color(0xFF717783)
    val Surface: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF202226) else Color(0xFFF4F5F7)
    val Canvas: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF121314) else Color.White
    val Panel: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF1A1C20) else Color.White
    val Grouped: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF121314) else Color(0xFFF4F5F7)
    val Ice: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF292A2B) else Color(0xFFF0F0F0)
    val Mint: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF25352E) else Color(0xFFEAF5EE)
    val Line: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFF2C2F34) else Color(0xFFEBEDF0)
    val Error: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFFF48771) else Color(0xFF9B3F36)
}

val Onest = FontFamily(Font(R.font.onest))
val MiSans = FontFamily(Font(R.font.misans_regular, FontWeight.Normal), Font(R.font.misans_medium, FontWeight.Medium))

private val CudTypography = Typography(
    displaySmall = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 35.sp),
    headlineLarge = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-.5).sp),
    headlineMedium = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 29.sp),
    titleLarge = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 29.sp),
    titleMedium = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = MiSans, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = MiSans, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = MiSans, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = MiSans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp),
)

fun systemMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
}.getOrDefault(true)

@Composable
fun CudBoxTheme(preferences: AppPreferences = AppPreferences(), content: @Composable () -> Unit) {
    val dark = preferences.theme == ThemeChoice.Dark || (preferences.theme == ThemeChoice.System && isSystemInDarkTheme())
    val context = LocalContext.current
    val motion = preferences.animations && systemMotionEnabled(context)
    val accent = Color(if (dark) preferences.accent.dark else preferences.accent.light)
    CompositionLocalProvider(LocalAppPreferences provides preferences, LocalMotionAllowed provides motion,
        LocalDarkTheme provides dark, LocalAccent provides accent) {
        val blue = CudColors.Blue
        val ink = CudColors.Ink
        val surface = CudColors.Canvas
        val panel = CudColors.Panel
        val neutral = CudColors.Ice
        val scheme = if (dark) darkColorScheme() else lightColorScheme()
        MaterialTheme(
            colorScheme = scheme.copy(primary = blue, onPrimary = Color.White,
                primaryContainer = neutral, onPrimaryContainer = ink,
                secondary = blue, secondaryContainer = neutral, onSecondaryContainer = ink,
                background = surface, onBackground = ink, surface = panel, onSurface = ink,
                surfaceVariant = CudColors.Surface, onSurfaceVariant = CudColors.Muted,
                surfaceContainer = panel, surfaceContainerLow = panel, surfaceContainerHigh = CudColors.Surface,
                outline = CudColors.Line, outlineVariant = CudColors.Line, error = CudColors.Error),
            typography = CudTypography,
            shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(18.dp)),
        ) {
            CompositionLocalProvider(LocalContentColor provides ink, content = content)
        }
    }
}
