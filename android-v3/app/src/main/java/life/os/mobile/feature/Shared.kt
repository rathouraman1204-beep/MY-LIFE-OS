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

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.delay

enum class QuickAdd { Expense, Income, Transfer, Task, Habit, Journal }

/** Navigation and quick-add actions available to every screen. */
class AppActions(
    val go: (String) -> Unit,
    val add: (QuickAdd) -> Unit,
    val openPlanner: (String) -> Unit,
    val openTransactions: (accountId: String) -> Unit,
    val notify: (String) -> Unit,
)

val LocalActions = staticCompositionLocalOf<AppActions> { error("AppActions missing") }

val LifeOsUiState.currency get() = prefs?.currency ?: "INR"
val LifeOsUiState.timezone get() = prefs?.timezone ?: "Asia/Kolkata"
val LifeOsUiState.month get() = today.take(7)
fun LifeOsUiState.money(minor: Long) = Money.format(minor, currency)
/** Whole-unit display for estimates. */
fun LifeOsUiState.approx(minor: Long) = money(Math.round(minor / 100.0) * 100)
fun LifeOsUiState.expenseCategories(): List<String> =
    JsonLists.strings(prefs?.customExpenseCategoriesJson).ifEmpty { Defaults.expenseCategories }
fun LifeOsUiState.taskCategories(): List<String> =
    JsonLists.strings(prefs?.customTaskCategoriesJson).ifEmpty { Defaults.taskCategories }
fun LifeOsUiState.accountName(id: String?) = allAccounts.find { it.id == id }?.name ?: "Unknown account"
fun LifeOsUiState.payRule() = WorkPay.parse(workSettings?.payRuleJson)
fun LifeOsUiState.studyMinutes(from: String, to: String = from, subjectId: String? = null) =
    studySessions.filter { (subjectId == null || it.subjectId == subjectId) && DailyLogic.sessionDate(it, timezone) in from..to }
        .sumOf { it.durationMinutes }
fun LifeOsUiState.habitStatus(id: String, date: String = today) = habitLogs.find { it.habitId == id && it.date == date }?.status
fun LifeOsUiState.habitStats(habit: HabitEntity): HabitStats {
    val scheduled = runCatching { org.json.JSONArray(habit.scheduledDaysJson ?: "[]").length() }.getOrDefault(0)
    return HabitMath.compute(habit.id, habit.frequency, habit.targetDaysPerWeek, scheduled,
        habitLogs.filter { it.habitId == habit.id }.map { it.date to it.status }, today)
}

fun workLabel(day: WorkDayEntity?): String = when {
    day == null -> "Not marked"
    day.status == "worked" && day.units == 0.5 -> "Half day"
    else -> Labels.of(day.status)
}

fun taskMeta(task: TaskEntity) = listOfNotNull(
    Labels.timeRange(task.startTime, task.endTime), task.category, if (task.priority == "high") "High priority" else null,
).joinToString(" · ")

fun sortTasks(tasks: List<TaskEntity>) = tasks.sortedWith(
    compareBy<TaskEntity>({ it.status == "done" }, { it.startTime ?: "99" }, { listOf("high", "medium", "low").indexOf(it.priority) }),
)

fun routeForKind(kind: String) = when (kind) {
    "task" -> Routes.Planner
    "emi" -> Routes.Emi
    "salary" -> Routes.Work
    "savings" -> Routes.Savings
    "goal" -> Routes.Goals
    "project" -> Routes.Projects
    else -> Routes.Transactions
}

fun iconForKind(kind: String): ImageVector = when (kind) {
    "task" -> Icons.Rounded.CheckCircle
    "emi" -> Icons.Rounded.CreditCard
    "salary" -> Icons.Rounded.Work
    "savings" -> Icons.Rounded.Savings
    "goal" -> Icons.Rounded.Flag
    "project" -> Icons.Rounded.RocketLaunch
    else -> Icons.AutoMirrored.Rounded.ReceiptLong
}

fun categoryIcon(category: String): ImageVector = when (category) {
    "Dining & Coffee" -> Icons.Rounded.Restaurant
    "Transport" -> Icons.Rounded.DirectionsCar
    "Groceries" -> Icons.Rounded.ShoppingBasket
    "Housing & Rent" -> Icons.Rounded.Home
    "Utilities & Internet" -> Icons.Rounded.Bolt
    "Education & Books" -> Icons.AutoMirrored.Rounded.MenuBook
    "Health & Fitness" -> Icons.Rounded.Favorite
    "EMI & Debt" -> Icons.Rounded.CreditCard
    "Software & Tools" -> Icons.Rounded.Build
    "Personal & Leisure" -> Icons.Rounded.Celebration
    "Savings" -> Icons.Rounded.Savings
    else -> Icons.AutoMirrored.Rounded.ReceiptLong
}

fun accountIcon(type: String): ImageVector = when (type) {
    "bank" -> Icons.Rounded.AccountBalance
    "cash" -> Icons.Rounded.Payments
    "savings" -> Icons.Rounded.Savings
    "credit" -> Icons.Rounded.CreditCard
    else -> Icons.Rounded.AccountBalanceWallet
}

@Composable
fun TransactionRow(state: LifeOsUiState, tx: TransactionEntity, showDate: Boolean = true, onClick: () -> Unit) {
    val c = LocalChromium.current
    val expected = tx.type == "income" && tx.incomeStatus == "expected"
    val (icon, tint) = when (tx.type) {
        "income" -> Icons.Rounded.SouthWest to c.success
        "transfer" -> Icons.Rounded.SwapHoriz to c.info
        else -> categoryIcon(tx.category) to c.accent
    }
    val detail = when (tx.type) {
        "transfer" -> "${state.accountName(tx.accountId)} → ${state.accountName(tx.toAccountId)}"
        else -> if (expected) "Expected · ${state.accountName(tx.accountId)}" else "${tx.category} · ${state.accountName(tx.accountId)}"
    }
    ListRow(
        tx.description.ifBlank { tx.category },
        if (showDate) "${Labels.relative(tx.date, state.today)} · $detail" else detail,
        icon, tint, onClick,
    ) {
        val sign = when (tx.type) { "expense" -> "−"; "income" -> "+"; else -> "" }
        Amount(sign + state.money(tx.amountMinor), color = when {
            expected -> c.textMuted
            tx.type == "income" -> c.success
            tx.type == "transfer" -> c.info
            else -> c.textPrimary
        })
    }
}

@Composable
fun <T> Rows(items: List<T>, row: @Composable (T) -> Unit) {
    ListCard {
        items.forEachIndexed { i, item ->
            if (i > 0) Hairline()
            row(item)
        }
    }
}

@Composable
fun AccountPicker(label: String, accounts: List<AccountEntity>, selected: String?, onSelect: (String) -> Unit) {
    Choices(label, accounts, accounts.find { it.id == selected }, { it.name }) { onSelect(it.id) }
}

@Composable
fun AmountField(value: String, onChange: (String) -> Unit, currency: String, label: String = "Amount", supporting: String? = null) =
    ChromiumTextField(value, onChange, "$label (${DailyLogic.currencySymbol(currency)})", keyboardOptions = DecimalKeys, supporting = supporting)

@Composable
fun HeroCard(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalChromium.current
    val glass = LocalChromiumMotion.current.glassLevel > 0
    val end = if (!glass) c.hero else if (c.dark) Color(0xFF3D2F5E) else Color(0xFF52388C)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(c.hero, end)))
            .then(if (glass) Modifier.border(1.dp, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.4f to Color.White.copy(alpha = 0.04f)), RoundedCornerShape(24.dp)) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    val c = LocalChromium.current
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, color = c.onHeroMuted, style = MaterialTheme.typography.bodySmall, maxLines = lines(1))
        FitText(value, MaterialTheme.typography.titleMedium, c.onHero)
    }
}

/** Screen width adjusted for text size, so layouts can adapt to narrow phones and large text. */
@Composable
fun usableWidth(): Float = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale

@Composable
fun HeroButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, primary: Boolean = true, onClick: () -> Unit) {
    val c = LocalChromium.current
    Button(
        onClick, modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        colors = if (primary) ButtonDefaults.buttonColors(c.onHero, c.hero)
        else ButtonDefaults.buttonColors(Color.White.copy(alpha = 0.14f).compositeOver(c.hero), c.onHero),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, maxLines = lines(1), overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** Current time, ticking only while the focus timer runs. */
@Composable
fun rememberNow(running: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        now = System.currentTimeMillis()
        while (running) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

fun timerDisplay(timer: ActiveTimerEntity?, now: Long): String {
    val elapsed = DailyLogic.timerElapsed(timer, now)
    return if (timer?.mode == "pomodoro" && timer.targetDurationMs > 0) Labels.timer((timer.targetDurationMs - elapsed + 999).coerceAtLeast(0))
    else Labels.timer(elapsed)
}

@Composable
fun rememberSpeech(prompt: String, onFinished: () -> Unit = {}, onResult: (String) -> Unit): () -> Unit {
    val actions = LocalActions.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        onFinished()
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onResult)
    }
    return {
        try {
            launcher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt))
        } catch (e: ActivityNotFoundException) {
            actions.notify("Voice input isn't available on this phone.")
        }
    }
}
