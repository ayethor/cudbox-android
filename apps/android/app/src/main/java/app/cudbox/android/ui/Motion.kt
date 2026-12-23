package app.cudbox.android.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun PageTransition(key: String, modifier: Modifier = Modifier, content: @Composable (String) -> Unit) {
    val motion = LocalMotionAllowed.current
    AnimatedContent(key, modifier, transitionSpec = {
        if (motion) (fadeIn(tween(180, delayMillis = 30)) + slideInHorizontally(tween(220)) { it / 35 }) togetherWith fadeOut(tween(100))
        else EnterTransition.None togetherWith ExitTransition.None
    }, label = "page", content = { content(it) })
}
