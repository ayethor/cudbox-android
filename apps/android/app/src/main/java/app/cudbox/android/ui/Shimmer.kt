package app.cudbox.android.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp

/** A quiet loading surface for thumbnails and skeleton rows. */
@Composable
fun ShimmerBox(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(10.dp)) {
    val motion = LocalMotionAllowed.current
    val base = CudColors.Surface
    if (!motion) {
        Box(modifier.clip(shape).background(base))
        return
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(0f, 1f,
        infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart), label = "shimmer.shift")
    val highlight = if (LocalDarkTheme.current) CudColors.Line else Color.White
    Box(modifier.clip(shape).drawWithCache {
        val width = size.width.coerceAtLeast(1f)
        val brush = Brush.linearGradient(listOf(base, highlight, base),
            start = Offset.Zero, end = Offset(width, size.height.coerceAtLeast(1f)))
        onDrawBehind {
            drawRect(base)
            val x = -width + shift * width * 2f
            withTransform({ translate(left = x) }) { drawRect(brush) }
        }
    })
}
