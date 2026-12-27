package life.os.mobile.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChromiumCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .chromiumGlass(RoundedCornerShape(24.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun ChromiumBarChart(values: List<Pair<String, Long>>, modifier: Modifier = Modifier) {
    val colors = LocalChromium.current
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    Row(modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        values.forEach { (label, value) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((8 + (64 * value / max)).toInt().dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (value == 0L) colors.elevated else colors.accent.copy(alpha = 0.85f)),
                )
                Text(label, color = colors.textMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun ChromiumPageHeader(title: String, subtitle: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    val colors = LocalChromium.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = colors.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = colors.textSecondary, fontSize = 13.sp)
        }
        if (action != null && onAction != null) ChromiumButton(action, onAction, filled = true)
    }
}

@Composable
fun ChromiumKpi(label: String, value: String, detail: String? = null, modifier: Modifier = Modifier) {
    val colors = LocalChromium.current
    ChromiumCard(modifier) {
        Text(label, color = colors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(value, color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (!detail.isNullOrBlank()) Text(detail, color = colors.textSecondary, fontSize = 12.sp)
    }
}

@Composable
fun ChromiumChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalChromium.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) colors.accent else colors.elevated.copy(alpha = 0.7f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) colors.accentForeground else colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    }
}

@Composable
fun ChromiumButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
) {
    val colors = LocalChromium.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "btn")
    Box(
        modifier = modifier
            .height(50.dp)
            .scale(scale)
            .clip(RoundedCornerShape(ChromiumRadius.pill))
            .background(if (filled) colors.accent else colors.elevated)
            .border(1.dp, if (filled) colors.accent else colors.border, RoundedCornerShape(ChromiumRadius.pill))
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (filled) colors.accentForeground else colors.textPrimary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ChromiumTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = true,
    password: Boolean = false,
) {
    val colors = LocalChromium.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(ChromiumRadius.sm),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.accent,
            unfocusedBorderColor = colors.border,
            focusedTextColor = colors.textPrimary,
            unfocusedTextColor = colors.textPrimary,
            focusedLabelColor = colors.accent,
            unfocusedLabelColor = colors.textMuted,
            cursorColor = colors.accent,
            focusedContainerColor = colors.elevated,
            unfocusedContainerColor = colors.elevated,
        ),
    )
}

@Composable
fun ChromiumTaskRow(
    title: String,
    done: Boolean,
    onToggle: () -> Unit,
    meta: String? = null,
) {
    val colors = LocalChromium.current
    val bg by animateColorAsState(if (done) colors.elevated.copy(alpha = 0.7f) else colors.elevated, label = "task")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (done) colors.accent else Color.Transparent)
                .border(1.5.dp, if (done) colors.accent else colors.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.accentForeground, modifier = Modifier.size(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (done) colors.textMuted else colors.textPrimary,
                fontWeight = FontWeight.Medium,
                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
            )
            if (!meta.isNullOrBlank()) Text(meta, color = colors.textMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun ChromiumEmptyState(title: String, detail: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val colors = LocalChromium.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(ChromiumSpace.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ChromiumSpace.sm),
    ) {
        Text(title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text(detail, color = colors.textSecondary)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(ChromiumSpace.sm))
            ChromiumButton(action, onAction)
        }
    }
}

@Composable
fun ChromiumLoadingState() {
    Box(Modifier.fillMaxWidth().padding(ChromiumSpace.xl), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = LocalChromium.current.accent)
    }
}

@Composable
fun ChromiumSearchBar(value: String, onValueChange: (String) -> Unit, placeholder: String = "Search LifeOS") {
    ChromiumTextField(value, onValueChange, placeholder)
}

@Composable
fun ChromiumChatBubble(text: String, fromUser: Boolean) {
    val colors = LocalChromium.current
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        contentAlignment = if (fromUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Text(
            text,
            color = if (fromUser) colors.accentForeground else colors.textPrimary,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(if (fromUser) colors.accent else colors.elevated)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun ChromiumMetric(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalChromium.current
    ChromiumCard(modifier) {
        Text(label, color = colors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(value, color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}
