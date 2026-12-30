package life.os.mobile.feature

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
import life.os.mobile.app.*
import life.os.mobile.core.common.*
import life.os.mobile.core.database.*
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A sheet with a pinned save action. [validate] returns a message to show, or null to run [onSave] once and close.
 */
@Composable
fun FormSheet(
    title: String,
    onClose: () -> Unit,
    save: String = "Save",
    validate: () -> String?,
    onSave: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    AppSheet(title, onClose, footer = {
        FormError(error)
        PrimaryButton(save, !done) {
            if (!done) {
                error = validate()
                if (error == null) {
                    done = true
                    onSave()
                    onClose()
                }
            }
        }
    }, content = content)
}

/** First failing check wins. */
fun requireAll(vararg rules: Pair<Boolean, String>): String? = rules.firstOrNull { !it.first }?.second

const val AmountError = "Enter an amount greater than 0."

@Composable
fun rememberText(initial: String = "") = rememberSaveable { mutableStateOf(initial) }

fun moneyInput(minor: Long?) = if (minor == null || minor == 0L) "" else DailyLogic.amountInput(minor)

fun String.orNull(): String? = trim().ifBlank { null }

/** Keeps an imported value selectable even when it isn't one of the standard options. */
fun withCurrent(options: List<String>, current: String?) = if (current.isNullOrBlank() || current in options) options else options + current

/** A list screen with a floating add button. */
@Composable
fun AddScreen(addLabel: String, onAdd: (() -> Unit)?, content: LazyListScope.() -> Unit) {
    val c = LocalChromium.current
    Box(Modifier.fillMaxSize()) {
        ScreenList(96.dp, content)
        if (onAdd != null) ExtendedFloatingActionButton(
            onClick = onAdd, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = c.accent, contentColor = c.accentForeground,
            icon = { Icon(Icons.Rounded.Add, null) }, text = { Text(addLabel) },
        )
    }
}

@Composable
fun CardHeader(title: String, subtitle: String? = null, icon: ImageVector? = null, tint: Color? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) IconBadge(icon, tint)
        val below = trailing != null && largeText()
        Column(Modifier.weight(1f)) {
            Title(title)
            if (!subtitle.isNullOrBlank()) Caption(subtitle, maxLines = 2)
            if (below) Box(Modifier.padding(top = 4.dp)) { trailing?.invoke() }
        }
        if (!below) trailing?.invoke()
    }
}

@Composable
fun Section(title: String, action: String? = null, onAction: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column {
        SectionHeader(title, action, onAction)
        content()
    }
}

@Composable
fun FieldPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (largeText()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        first(Modifier.weight(1f))
        second(Modifier.weight(1f))
    }
}

@Composable
fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, supporting: String? = null) =
    ChromiumTextField(value, { onChange(it.filter(Char::isDigit).take(6)) }, label, modifier, NumberKeys, supporting = supporting)

@Composable
fun NotesField(value: String, onChange: (String) -> Unit, label: String = "Notes (optional)") =
    ChromiumTextField(value, onChange, label, singleLine = false, minLines = 2)

@Composable
fun HeroHeader(label: String, value: String) {
    val c = LocalChromium.current
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, color = c.onHeroMuted, style = MaterialTheme.typography.bodyMedium)
        Amount(value, color = c.onHero, large = true)
    }
}

@Composable
fun HeroStats(vararg stats: Pair<String, String>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        stats.forEach { (l, v) -> HeroStat(l, v, Modifier.weight(1f)) }
    }
}

/** Returns a launcher that reads a user-picked text file off the main thread. */
@Composable
fun rememberTextPicker(onRead: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onRead)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            }
            if (text.isNullOrBlank()) actions.notify("Couldn't read that file.") else callback(text)
        }
    }
    return { runCatching { launcher.launch(arrayOf("*/*")) }.onFailure { actions.notify("No file picker is available.") } }
}

/** Returns a launcher that saves text to a user-chosen file. */
@Composable
fun rememberTextSaver(mime: String, produce: suspend () -> String): (String) -> Unit {
    val context = LocalContext.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val source by rememberUpdatedState(produce)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                val text = source()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
            }.isSuccess
            actions.notify(if (ok) "File saved" else "Couldn't save the file.")
        }
    }
    return { name -> runCatching { launcher.launch(name) }.onFailure { actions.notify("No file picker is available.") } }
}

/** Monday-first month grid. */
@Composable
fun MonthGrid(month: String, cell: @Composable (date: String, day: Int) -> Unit) {
    val ym = java.time.YearMonth.parse(month)
    val offset = ym.atDay(1).dayOfWeek.value - 1
    val cells = List(offset) { 0 } + (1..ym.lengthOfMonth()).toList()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f).clearAndSetSemantics {}, color = LocalChromium.current.textMuted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
        }
        cells.chunked(7).forEach { week ->
            Row {
                (0 until 7).forEach { i ->
                    val d = week.getOrElse(i) { 0 }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (d > 0) cell(ym.atDay(d).toString(), d) }
                }
            }
        }
    }
}
