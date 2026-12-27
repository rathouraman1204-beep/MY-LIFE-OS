package life.os.mobile.core.designsystem

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

data class ChromiumMotion(
    val reducedMotion: Boolean = false,
    val glassLevel: Int = 2,
    val textScale: Float = 1f,
)

val LocalChromiumMotion = compositionLocalOf { ChromiumMotion() }
val LocalHazeState = compositionLocalOf<HazeState?> { null }

@Composable
fun Modifier.chromiumGlass(
    shape: RoundedCornerShape = RoundedCornerShape(ChromiumRadius.lg),
    strong: Boolean = false,
): Modifier {
    val colors = LocalChromium.current
    val motion = LocalChromiumMotion.current
    val haze = LocalHazeState.current
    val alpha = when {
        motion.glassLevel == 0 -> 1f
        colors.dark -> 0.92f
        else -> 0.96f
    }
    val blur = when {
        motion.reducedMotion || motion.glassLevel == 0 -> 0.dp
        motion.glassLevel == 1 -> 8.dp
        else -> 12.dp
    }
    val glass = this
        .clip(shape)
        .then(
            if (haze != null && motion.glassLevel > 0 && !motion.reducedMotion) {
                Modifier.hazeChild(state = haze, shape = shape)
            } else if (blur > 0.dp && Build.VERSION.SDK_INT >= 31) {
                Modifier.blur(if (strong) blur + 4.dp else blur)
            } else {
                Modifier
            },
        )
        .background(colors.surface.copy(alpha = alpha), shape)
        .border(1.dp, Color.White.copy(alpha = if (colors.dark) 0.16f else 0.42f), shape)
    return glass
}

@Composable
fun ChromiumNavigationBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalChromium.current
    val motion = LocalChromiumMotion.current
    val haptics = LocalHapticFeedback.current
    val itemWidth = 78.dp
    val highlight by animateDpAsState(
        targetValue = itemWidth * selectedIndex.coerceAtLeast(0),
        animationSpec = if (motion.reducedMotion) spring(stiffness = Spring.StiffnessHigh) else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "tab",
    )
    Box(
        modifier = modifier
            .chromiumGlass(CircleShapeAsRounded())
            .padding(6.dp),
    ) {
        if (selectedIndex >= 0) {
            Box(
                Modifier
                    .offset(x = highlight)
                    .width(itemWidth)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.92f)),
            )
        }
        Row {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    Modifier
                        .width(itemWidth)
                        .height(42.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            label,
                            color = if (selected) colors.accentForeground else colors.textSecondary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = (12 * motion.textScale).sp,
                        )
                    }
                }
            }
        }
    }
}

private fun CircleShapeAsRounded() = RoundedCornerShape(999.dp)

@Composable
fun ChromiumFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(58.dp)
            .chromiumGlass(CircleShapeAsRounded(), strong = true)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun ChromiumDrawer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(320.dp)
            .chromiumGlass(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
            .statusBarsPadding()
            .padding(18.dp),
        content = content,
    )
}

@Composable
fun ChromiumDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalChromium.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .chromiumGlass(RoundedCornerShape(28.dp), strong = true)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
            content()
        }
    }
}

@Composable
fun ChromiumBottomSheet(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .chromiumGlass(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), strong = true)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun ChromiumTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    navigation: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalChromium.current
    val motion = LocalChromiumMotion.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .chromiumGlass(RoundedCornerShape(22.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigation()
        Text(
            title,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = (17 * motion.textScale).sp,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        actions()
    }
}

@Composable
fun ChromiumProgressIndicator(progress: Float, modifier: Modifier = Modifier) {
    val colors = LocalChromium.current
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(colors.elevated),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(8.dp)
                .clip(CircleShape)
                .background(colors.accent),
        )
    }
}

@Composable
fun ChromiumStatusIndicator(label: String, tone: String = "info") {
    val colors = LocalChromium.current
    val tint = when (tone) {
        "ok" -> colors.success
        "warn" -> colors.warning
        "bad" -> colors.danger
        else -> colors.accent
    }
    Row(
        Modifier
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
        Text(label, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun ChromiumErrorState(title: String, detail: String, action: String? = null, onAction: (() -> Unit)? = null) {
    ChromiumEmptyState(title, detail, action, onAction)
}

@Composable
fun ChromiumHairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LocalChromium.current.border.copy(alpha = 0.7f)))
}

@Composable
fun ChromiumInlineProgress() {
    CircularProgressIndicator(color = LocalChromium.current.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
}

fun glassRadius(size: Dp = ChromiumRadius.lg) = RoundedCornerShape(size)
