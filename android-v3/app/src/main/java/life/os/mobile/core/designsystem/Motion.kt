package life.os.mobile.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** Shared motion timings. Reduced motion snaps instead of springing. */
object AmaxMotion {
    const val FADE_MS = 220

    fun <T> settle(reduced: Boolean): AnimationSpec<T> =
        if (reduced) tween(0) else spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

    fun fade(reduced: Boolean) = tween<Float>(if (reduced) 0 else FADE_MS, easing = FastOutSlowInEasing)
}

@Composable
fun rememberPressInteraction(): MutableInteractionSource = remember { MutableInteractionSource() }

@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    val reduced = LocalChromiumMotion.current.reducedMotion
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (!reduced && pressed) 0.97f else 1f, AmaxMotion.fade(reduced), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
