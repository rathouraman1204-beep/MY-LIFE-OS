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
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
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

data class ChromiumMotion(
    val reducedMotion: Boolean = false,
    val glassLevel: Int = 2,
    val textScale: Float = 1f,
)

val LocalChromiumMotion = compositionLocalOf { ChromiumMotion() }

/**
 * Opaque card colours for each Glass level. Glass adds a faint accent tint and a lighter edge.
 * Nothing is blurred or made see-through.
 */
fun glassColors(colors: ChromiumPalette, level: Int): Pair<Color, Color> = when (level) {
    0 -> colors.surface to colors.border
    1 -> colors.accent.copy(alpha = 0.025f).compositeOver(colors.surface) to
        colors.accent.copy(alpha = 0.10f).compositeOver(colors.border)
    else -> colors.accent.copy(alpha = 0.045f).compositeOver(colors.surface) to
        colors.accent.copy(alpha = 0.18f).compositeOver(colors.border)
}

@Composable
fun Modifier.chromiumGlass(shape: Shape = RoundedCornerShape(20.dp), strong: Boolean = false): Modifier {
    val colors = LocalChromium.current
    val level = LocalChromiumMotion.current.glassLevel
    val (fill, edge) = glassColors(colors, level)
    val background = if (level > 0) {
        Modifier.background(Brush.verticalGradient(listOf(if (colors.dark) fill else colors.surface, if (colors.dark) colors.surface else fill)))
    } else {
        Modifier.background(fill)
    }
    return this
        .then(if (level > 0 && !colors.dark) Modifier.shadow(if (strong) 6.dp else 2.dp, shape, ambientColor = colors.accent, spotColor = colors.accent.copy(alpha = 0.35f)) else Modifier)
        .clip(shape)
        .then(background)
        .border(1.dp, edge, shape)
}

@Composable
fun <T> motionSpec(durationMs: Int = 200): FiniteAnimationSpec<T> =
    if (LocalChromiumMotion.current.reducedMotion) snap() else tween(durationMs)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(title: String, onDismiss: () -> Unit, footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalChromium.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp).size(36.dp, 4.dp).clip(CircleShape).background(colors.outline.copy(alpha = 0.6f)))
        },
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = if (footer == null) 20.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
                content()
            }
            // Keeps the main action visible above the keyboard.
            if (footer != null) Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = footer)
        }
    }
}

@Composable
fun ChromiumDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    AppSheet(title, onDismiss, content = content)

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String = "Delete",
    destructive: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalChromium.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(title, color = colors.textPrimary) },
        text = { Text(message, color = colors.textSecondary) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirm, color = if (destructive) colors.danger else colors.accent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) } },
    )
}

/** A delete action that always asks first. */
@Composable
fun DeleteButton(label: String, message: String, onDelete: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    TextButton(onClick = { asking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Outlined.Delete, null, tint = LocalChromium.current.danger, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = LocalChromium.current.danger)
    }
    if (asking) ConfirmDialog("$label?", message, onDismiss = { asking = false }, onConfirm = onDelete)
}

@Composable
fun ChromiumProgressIndicator(progress: Float, modifier: Modifier = Modifier, color: Color? = null) {
    val colors = LocalChromium.current
    val value = progress.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(colors.border)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f) },
    ) {
        Box(Modifier.fillMaxWidth(value).fillMaxHeight().clip(CircleShape).background(color ?: colors.accent))
    }
}

@Composable
fun toneColor(tone: String): Color {
    val c = LocalChromium.current
    return when (tone) {
        "ok" -> c.success
        "warn" -> c.warning
        "bad" -> c.danger
        "muted" -> c.textSecondary
        "info" -> c.info
        else -> c.accent
    }
}

@Composable
fun ChromiumStatusIndicator(label: String, tone: String = "accent") {
    val colors = LocalChromium.current
    val tint = toneColor(tone)
    Text(
        label, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(colors.soft(tint)).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun Banner(text: String, tone: String = "info", icon: ImageVector = Icons.Outlined.Info, action: String? = null, onAction: (() -> Unit)? = null) {
    val colors = LocalChromium.current
    val tint = toneColor(tone)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.soft(tint))
            .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(text, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action, color = tint) }
    }
}

@Composable
fun ChromiumErrorState(title: String, detail: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().background(LocalChromium.current.canvas), contentAlignment = Alignment.Center) {
        EmptyState(Icons.Outlined.ErrorOutline, title, detail, action, onAction)
    }
}

@Composable
fun Hairline() = HorizontalDivider(color = LocalChromium.current.border)
