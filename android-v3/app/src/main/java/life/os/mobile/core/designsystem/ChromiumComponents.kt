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

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import life.os.mobile.core.common.Labels

@Composable
fun ChromiumCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    spacing: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = rememberPressInteraction()
    Column(
        modifier.fillMaxWidth().chromiumGlass()
            .then(if (onClick != null) Modifier.pressScale(press).clickable(interactionSource = press, indication = LocalIndication.current, role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** A card holding a list of rows separated by hairlines. */
@Composable
fun ListCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    ChromiumCard(modifier, padding = 0.dp, spacing = 0.dp, content = content)

@Composable
fun ScreenList(bottomSpace: Dp = 24.dp, content: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomSpace + LocalBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** True when Android's font or display scaling leaves little room for side-by-side content. */
@Composable
fun largeText(): Boolean = LocalDensity.current.fontScale >= 1.3f

@Composable
fun lines(normal: Int): Int = if (largeText() && normal < 50) normal * 2 else normal

@Composable
fun Title(text: String, modifier: Modifier = Modifier, maxLines: Int = 2) =
    Text(text, modifier, color = LocalChromium.current.textPrimary, style = MaterialTheme.typography.titleMedium, maxLines = lines(maxLines), overflow = TextOverflow.Ellipsis)

@Composable
fun Body(text: String, modifier: Modifier = Modifier, color: Color? = null, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color = color ?: LocalChromium.current.textSecondary, style = MaterialTheme.typography.bodyMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color? = null, maxLines: Int = 3) =
    Text(text, modifier, color = color ?: LocalChromium.current.textMuted, style = MaterialTheme.typography.bodySmall, maxLines = lines(maxLines), overflow = TextOverflow.Ellipsis)

@Composable
fun Amount(text: String, modifier: Modifier = Modifier, color: Color? = null, large: Boolean = false) =
    if (large) FitText(text, MaterialTheme.typography.displaySmall, color ?: LocalChromium.current.textPrimary, modifier)
    else Text(text, modifier, color = color ?: LocalChromium.current.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)

/** One line of text that shrinks to fit, so large amounts are never cut off. */
@Composable
fun FitText(text: String, style: androidx.compose.ui.text.TextStyle, color: Color, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val max = constraints.maxWidth
        val fitted = remember(text, style, max) {
            val width = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width
            if (width <= max || width == 0) style else style.copy(fontSize = style.fontSize * (max.toFloat() / width * 0.97f).coerceAtLeast(0.4f))
        }
        Text(text, color = color, style = fitted, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Title(title, Modifier.weight(1f).padding(start = 4.dp).semantics { heading() })
        if (action != null && onAction != null) LinkButton(action, onAction)
    }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick, modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
        Text(text, color = LocalChromium.current.accent, maxLines = lines(1))
    }
}

@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tint: Color? = null,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalChromium.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconBadge(icon, tint)
        val below = trailing != null && LocalDensity.current.fontScale >= 1.5f
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.textPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = lines(2), overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Caption(subtitle, maxLines = 2)
            if (below) Box(Modifier.padding(top = 4.dp)) { trailing?.invoke() }
        }
        if (!below) trailing?.invoke()
        if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.textMuted)
    }
}

@Composable
fun KeyValue(label: String, value: String, color: Color? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Body(label, Modifier.weight(1f))
        Text(value, color = color ?: LocalChromium.current.textPrimary, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End)
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color? = null, detail: String? = null) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Caption(label, maxLines = 1)
        FitText(value, MaterialTheme.typography.titleMedium, color ?: LocalChromium.current.textPrimary)
        if (detail != null) Caption(detail, maxLines = 1)
    }
}

@Composable
fun StatRow(vararg stats: Pair<String, String>) {
    val perRow = if (largeText()) 2 else stats.size.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        stats.toList().chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (l, v) -> Stat(l, v, Modifier.weight(1f)) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun ChromiumBarChart(values: List<Pair<String, Long>>, modifier: Modifier = Modifier, describe: (Long) -> String = { it.toString() }) {
    val colors = LocalChromium.current
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    var picked by remember(values.size) { mutableIntStateOf(values.lastIndex) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        values.getOrNull(picked)?.let { Caption("${it.first}: ${describe(it.second)}", color = colors.textSecondary) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (values.size > 8) 2.dp else 6.dp)) {
            values.forEachIndexed { i, (label, value) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                        .selectable(i == picked, role = Role.Tab) { picked = i }
                        .clearAndSetSemantics { contentDescription = "$label ${describe(value)}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(88.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        val h = if (value <= 0) 4.dp else (8 + 80f * value / max).dp
                        Box(
                            Modifier.widthIn(max = 28.dp).fillMaxWidth().height(h).clip(RoundedCornerShape(6.dp))
                                .background(if (value <= 0) colors.border else if (i == picked) colors.accent else colors.accent.copy(alpha = 0.45f)),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(label, color = if (i == picked) colors.textPrimary else colors.textMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun ChromiumChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val colors = LocalChromium.current
    val shape = RoundedCornerShape(12.dp)
    val fg = if (selected) colors.onAccentSoft else colors.textPrimary
    Box(
        modifier.minimumInteractiveComponentSize().selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = false,
    ) {
        Row(
            Modifier.heightIn(min = 40.dp).clip(shape).background(if (selected) colors.accentSoft else colors.surface)
                .border(if (selected) 1.5.dp else 1.dp, if (selected) colors.accent else colors.border, shape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                val hue = iconHue(icon, null, colors)
                val glyph = if (hue == IconHue.Slate) fg else if (colors.dark) lerp(hue.base, Color.White, 0.4f) else hue.base
                Icon(icon, null, tint = glyph, modifier = Modifier.size(20.dp))
            }
            Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = lines(1), overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(label: String?, options: List<T>, selected: T?, text: (T) -> String = { Labels.of(it.toString()) }, onSelect: (T) -> Unit) {
    Column {
        if (label != null) FieldLabel(label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o -> ChromiumChip(text(o), o == selected, { onSelect(o) }) }
        }
    }
}

@Composable
fun <T> FilterRow(options: List<T>, selected: T, text: (T) -> String = { Labels.of(it.toString()) }, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> ChromiumChip(text(o), o == selected, { onSelect(o) }) }
    }
}

@Composable
fun <T> Segmented(options: List<T>, selected: T, text: (T) -> String = { Labels.of(it.toString()) }, onSelect: (T) -> Unit) {
    val colors = LocalChromium.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.elevated).padding(4.dp).selectableGroup()) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) colors.accent else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onSelect(o) }.padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text(o), color = if (on) colors.accentForeground else colors.textSecondary, style = MaterialTheme.typography.labelLarge, maxLines = lines(1), overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun ChromiumButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
    icon: ImageVector? = null,
) {
    val colors = LocalChromium.current
    val press = rememberPressInteraction()
    val inner: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, maxLines = lines(1), overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
    val shape = RoundedCornerShape(14.dp)
    val pad = PaddingValues(horizontal = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360) 8.dp else 16.dp, vertical = 10.dp)
    if (filled) {
        Button(onClick, modifier.pressScale(press).heightIn(min = 48.dp), enabled, shape = shape, interactionSource = press, contentPadding = pad, content = inner,
            colors = ButtonDefaults.buttonColors(colors.accent, colors.accentForeground, colors.elevated, colors.textMuted))
    } else {
        FilledTonalButton(onClick, modifier.pressScale(press).heightIn(min = 48.dp), enabled, shape = shape, interactionSource = press, contentPadding = pad, content = inner,
            colors = ButtonDefaults.filledTonalButtonColors(colors.accentSoft, colors.onAccentSoft, colors.elevated, colors.textMuted))
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    ChromiumButton(text, onClick, Modifier.fillMaxWidth(), enabled)

@Composable
fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color? = null) {
    IconButton(onClick) { Icon(icon, label, tint = tint ?: LocalChromium.current.textSecondary) }
}

@Composable
fun MoreMenu(label: String, vararg items: Pair<String, () -> Unit>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Icons.Rounded.MoreVert, label, { open = true })
        DropdownMenu(open, { open = false }, containerColor = LocalChromium.current.surface) {
            items.forEach { (text, action) ->
                DropdownMenuItem(text = { Text(text, color = LocalChromium.current.textPrimary) }, onClick = { open = false; action() })
            }
        }
    }
}

@Composable
fun FieldLabel(text: String) = Text(text, color = LocalChromium.current.textSecondary, style = MaterialTheme.typography.titleSmall)

@Composable
fun FormError(error: String?) {
    if (error != null) {
        Text(error, color = LocalChromium.current.danger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
    }
}

val DecimalKeys = KeyboardOptions(keyboardType = KeyboardType.Decimal)
val NumberKeys = KeyboardOptions(keyboardType = KeyboardType.Number)

@Composable
fun ChromiumTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = true,
    password: Boolean = false,
    minLines: Int = 1,
    supporting: String? = null,
) {
    val colors = LocalChromium.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = singleLine,
        minLines = minLines,
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = if (keyboardOptions == KeyboardOptions.Default) KeyboardOptions(capitalization = KeyboardCapitalization.Sentences) else keyboardOptions,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.accent, unfocusedBorderColor = colors.outline,
            focusedTextColor = colors.textPrimary, unfocusedTextColor = colors.textPrimary,
            focusedLabelColor = colors.accent, unfocusedLabelColor = colors.textMuted,
            cursorColor = colors.accent, focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
        ),
    )
}

@Composable
fun PickerField(label: String, value: String, icon: ImageVector, modifier: Modifier = Modifier, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    val colors = LocalChromium.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).border(1.dp, colors.outline, shape)
            .clickable(role = Role.Button, onClickLabel = "Change $label", onClick = onClick).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(label, color = colors.textMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Text(value, color = colors.textPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onClear != null) IconAction(Icons.Rounded.Close, "Clear $label", onClear) else Spacer(Modifier.width(8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, modifier: Modifier = Modifier, optional: Boolean = false, compact: String? = null, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (compact != null) ChromiumChip(compact, false, { open = true }, modifier.semantics { contentDescription = "$label: $compact" }, Icons.Rounded.CalendarToday)
    else PickerField(label, if (value.isBlank()) "Not set" else Labels.date(value), Icons.Rounded.CalendarToday, modifier,
        onClear = if (optional && value.isNotBlank()) ({ onChange("") }) else null) { open = true }
    if (open) {
        val initial = runCatching { LocalDate.parse(value) }.getOrDefault(LocalDate.now())
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, value: String, modifier: Modifier = Modifier, fallback: String = "09:00", onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickerField(label, if (value.isBlank()) "None" else Labels.time(value), Icons.Rounded.Schedule, modifier,
        onClear = if (value.isNotBlank()) ({ onChange("") }) else null) { open = true }
    if (open) {
        val initial = runCatching { LocalTime.parse(value.ifBlank { fallback }) }.getOrDefault(LocalTime.of(9, 0))
        val state = rememberTimePickerState(initial.hour, initial.minute, false)
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = LocalChromium.current.surface,
            title = { Text(label) },
            text = { TimeInput(state) },
            confirmButton = { TextButton({ onChange("%02d:%02d".format(java.util.Locale.ROOT, state.hour, state.minute)); open = false }) { Text("OK") } },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun PeriodSwitcher(label: String, onPrev: () -> Unit, onNext: () -> Unit, onReset: (() -> Unit)? = null) {
    val colors = LocalChromium.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous", onPrev)
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .then(if (onReset != null) Modifier.clickable(onClickLabel = "Go to today", onClick = onReset) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = colors.textPrimary, style = MaterialTheme.typography.titleMedium, maxLines = lines(1), textAlign = TextAlign.Center) }
        IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next", onNext)
    }
}

@Composable
fun MonthSwitcher(month: String, current: String, onChange: (String) -> Unit) {
    val ym = YearMonth.parse(month)
    PeriodSwitcher(Labels.month(month), { onChange(ym.minusMonths(1).toString()) }, { onChange(ym.plusMonths(1).toString()) }, { onChange(current) })
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalChromium.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.textPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle != null) Caption(subtitle)
        }
        Switch(checked, null)
    }
}

@Composable
fun SliderField(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, onChange: (Float) -> Unit) {
    Column {
        KeyValue(label, valueText)
        Slider(value.coerceIn(range), onChange, Modifier.semantics { contentDescription = label }, valueRange = range, steps = steps)
    }
}

@Composable
fun CheckCircle(checked: Boolean, label: String, onToggle: () -> Unit, tint: Color? = null) {
    val colors = LocalChromium.current
    val c = tint ?: colors.accent
    Box(
        Modifier.size(48.dp).clip(CircleShape).toggleable(checked, role = Role.Checkbox) { onToggle() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (checked) c else Color.Transparent)
                .border(2.dp, if (checked) c else colors.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(Icons.Rounded.Check, null, tint = colors.accentForeground, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
fun ChromiumTaskRow(
    title: String,
    done: Boolean,
    onToggle: () -> Unit,
    meta: String? = null,
    onOpen: (() -> Unit)? = null,
    tint: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalChromium.current
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckCircle(done, title, onToggle, tint)
        Column(
            Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = if (onOpen != null) "Edit" else "Toggle", onClick = onOpen ?: onToggle)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                title, color = if (done) colors.textMuted else colors.textPrimary, style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium, textDecoration = if (done) TextDecoration.LineThrough else null, maxLines = lines(2), overflow = TextOverflow.Ellipsis,
            )
            if (!meta.isNullOrBlank()) Caption(meta, maxLines = 1)
        }
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, detail: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val colors = LocalChromium.current
    val reduced = LocalChromiumMotion.current.reducedMotion
    var shown by remember { mutableStateOf(reduced) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, AmaxMotion.fade(reduced), label = "empty")
    Column(
        Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha }.padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(icon, size = 64.dp)
        Spacer(Modifier.height(4.dp))
        Text(title, color = colors.textPrimary, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(detail, color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(8.dp))
            ChromiumButton(action, onAction)
        }
    }
}

@Composable
fun ChromiumLoadingState() {
    Box(Modifier.fillMaxSize().background(LocalChromium.current.canvas), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = LocalChromium.current.accent, modifier = Modifier.semantics { contentDescription = "Loading" })
    }
}

@Composable
fun ChromiumSearchBar(value: String, onValueChange: (String) -> Unit, placeholder: String = "Search") {
    val colors = LocalChromium.current
    TextField(
        value, onValueChange, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(placeholder, color = colors.textMuted, maxLines = 1) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = colors.textMuted) },
        trailingIcon = if (value.isNotEmpty()) ({ IconAction(Icons.Rounded.Close, "Clear search", { onValueChange("") }) }) else null,
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.elevated, unfocusedContainerColor = colors.elevated,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
fun ChromiumChatBubble(text: String, fromUser: Boolean) {
    val colors = LocalChromium.current
    val shape = RoundedCornerShape(18.dp, 18.dp, if (fromUser) 4.dp else 18.dp, if (fromUser) 18.dp else 4.dp)
    Box(Modifier.fillMaxWidth(), contentAlignment = if (fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            text, color = if (fromUser) colors.accentForeground else colors.textPrimary, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.widthIn(max = 300.dp)
                .then(if (fromUser) Modifier.clip(shape).background(colors.accent) else Modifier.chromiumGlass(shape))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}
