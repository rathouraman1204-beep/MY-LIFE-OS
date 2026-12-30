package life.os.mobile.core.designsystem

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

/** Height covered by the floating bottom bar. Scrolling content adds it as end padding. */
val LocalBottomInset = compositionLocalOf { 0.dp }

/** The strongest tint the backdrop can reach, used to check contrast. */
fun backdropTint(c: ChromiumPalette, level: Int): Color =
    c.accent.copy(alpha = when (level) { 0 -> 0f; 1 -> 0.05f; else -> 0.09f }).compositeOver(c.canvas)

/** Translucent card fill. Cards only sit over the backdrop, whose tint is bounded. */
fun cardGlass(c: ChromiumPalette, level: Int): Color = when (level) {
    0 -> c.surface
    1 -> c.surface.copy(alpha = 0.86f)
    else -> c.surface.copy(alpha = 0.72f)
}

/** Fill of the floating bar. Opaque enough to keep labels readable over any content. */
fun barGlass(c: ChromiumPalette, level: Int, blurred: Boolean): Color {
    val base = if (c.dark) c.elevated else c.surface
    return when {
        level == 0 -> base
        !blurred -> base.copy(alpha = 0.95f)
        level == 1 -> base.copy(alpha = 0.88f)
        else -> base.copy(alpha = if (c.dark) 0.82f else 0.80f)
    }
}

/** A faint, diffuse wash behind the page. */
fun DrawScope.drawBackdrop(c: ChromiumPalette, level: Int) {
    drawRect(c.canvas)
    if (level == 0 || size.minDimension <= 0f) return
    val tint = backdropTint(c, level)
    fun glow(x: Float, y: Float, r: Float) {
        val center = Offset(size.width * x, size.height * y)
        val radius = size.maxDimension * r
        drawCircle(Brush.radialGradient(listOf(tint, tint.copy(alpha = 0f)), center, radius), radius, center)
    }
    glow(0.1f, 0.12f, 0.42f)
    glow(0.95f, 0.7f, 0.38f)
}

@Composable
fun Modifier.appBackdrop(): Modifier {
    val c = LocalChromium.current
    val level = LocalChromiumMotion.current.glassLevel
    return drawBehind { drawBackdrop(c, level) }
}

/** Light catches the top edge and fades toward the bottom. */
fun glassEdge(c: ChromiumPalette, edge: Color): Brush = Brush.verticalGradient(
    0f to (if (c.dark) Color.White.copy(alpha = 0.22f).compositeOver(edge) else Color.White),
    0.45f to edge,
    1f to edge,
)

/** Soft depth drawn only outside [shape], so it never darkens a translucent fill. */
fun Modifier.outerShadow(shape: Shape, color: Color, spread: Dp = 10.dp, drop: Dp = 3.dp): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val inside = Path().apply { addOutline(outline) }
    val steps = 8
    val reach = spread.toPx()
    val dy = drop.toPx()
    val rings = (1..steps).map { i ->
        val grow = reach * i / steps
        Path().apply {
            addOutline(shape.createOutline(Size(size.width + grow * 2, size.height + grow * 2), layoutDirection, this@drawWithCache))
            translate(Offset(-grow, -grow + dy))
        }
    }
    val ring = color.copy(alpha = color.alpha / steps)
    onDrawBehind {
        clipPath(inside, ClipOp.Difference) { rings.forEach { drawPath(it, ring) } }
    }
}

/** A recording of the page, shared with floating controls that sit beside it. */
@Stable
class Backdrop(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
}

val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

fun blurSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun rememberBackdrop(): Backdrop? {
    val layer = rememberGraphicsLayer()
    val on = blurSupported() && LocalChromiumMotion.current.glassLevel > 0
    return remember(layer, on) { if (on) Backdrop(layer) else null }
}

/** Records this content for [backdrop] and draws it unchanged. */
@Composable
fun Modifier.backdropSource(backdrop: Backdrop?): Modifier {
    if (backdrop == null) return this
    val c = LocalChromium.current
    val level = LocalChromiumMotion.current.glassLevel
    return onGloballyPositioned { backdrop.origin = it.positionInRoot() }.drawWithContent {
        if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@drawWithContent drawContent()
        backdrop.layer.record {
            drawBackdrop(c, level)
            this@drawWithContent.drawContent()
        }
        drawLayer(backdrop.layer)
    }
}

/**
 * Draws a blurred copy of the backdrop inside [shape]. The effect lives on its own layer,
 * so children of this node stay sharp. Never use this inside the matching source.
 */
@Composable
fun Modifier.backdropBlur(shape: Shape): Modifier {
    val backdrop = LocalBackdrop.current ?: return this
    val blurred = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val radius = with(LocalDensity.current) { (if (LocalChromiumMotion.current.glassLevel == 1) 12.dp else 18.dp).toPx() }
    return onGloballyPositioned { origin = it.positionInRoot() }.drawWithCache {
        val clip = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val margin = radius.toInt()
        val area = IntSize(size.width.toInt() + margin * 2, size.height.toInt() + margin * 2)
        blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        blurred.topLeft = IntOffset(-margin, -margin)
        onDrawBehind {
            if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@onDrawBehind
            val shift = backdrop.origin - origin
            blurred.record(area) { translate(shift.x + margin, shift.y + margin) { drawLayer(backdrop.layer) } }
            clipPath(clip) { drawLayer(blurred) }
        }
    }
}

/** True when Android's "Remove animations" accessibility setting is on. */
@Composable
fun systemMotionOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
