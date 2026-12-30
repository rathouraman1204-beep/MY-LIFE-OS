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
import life.os.mobile.app.*
import life.os.mobile.core.common.*
import life.os.mobile.core.database.*
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.*

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickExpenseSheet(state: LifeOsUiState, vm: LifeOsViewModel, onDone: () -> Unit) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    if (state.accounts.isEmpty()) {
        AppSheet("Add expense", onDone) {
            EmptyState(Icons.Outlined.AccountBalanceWallet, "Add an account first", "Expenses are paid from an account such as Cash or your bank.", "Go to Accounts") {
                onDone(); actions.go(Routes.Accounts)
            }
        }
        return
    }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(DailyLogic.presets.first().category) }
    var accountId by rememberSaveable { mutableStateOf(DailyLogic.defaultAccount(state.accounts, state.device.lastAccountId)) }
    var date by rememberSaveable { mutableStateOf(state.today) }
    var more by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val preset = DailyLogic.presets.find { it.category == category }
    val label = preset?.label ?: category
    val focus = remember { FocusRequester() }
    val speak = rememberSpeech("Say an expense, like 120 for lunch") { spoken ->
        val draft = ExpenseText.read(spoken, state.currency)
        if (draft == null) error = "Couldn't find one amount in \"$spoken\". Type it below."
        else { amount = draft.amount; category = draft.category; note = draft.note; error = null }
    }
    fun save() {
        if (saved) return
        error = when {
            !DailyLogic.validAmount(amount) -> "Enter an amount greater than 0."
            state.accounts.none { it.id == accountId } -> "Choose an account."
            else -> null
        }
        if (error != null) return
        saved = true
        vm.addQuickExpense(
            Money.parseToMinor(amount), category, if (label == "Other") "Quick Expense" else label,
            preset?.essentiality ?: DailyLogic.defaultEssentiality(category), accountId, date, note,
        )
        onDone()
    }

    AppSheet("Add expense", onDone, footer = {
        FormError(error)
        PrimaryButton(if (DailyLogic.validAmount(amount)) "Save ${state.money(Money.parseToMinor(amount))}" else "Save expense", !saved) { save() }
    }) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.elevated).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(DailyLogic.currencySymbol(state.currency), style = MaterialTheme.typography.headlineLarge, color = c.textSecondary)
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                amount, { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12); error = null },
                Modifier.weight(1f).focusRequester(focus).testTag("expense-amount").semantics { contentDescription = "Amount" },
                textStyle = MaterialTheme.typography.displaySmall.copy(color = c.textPrimary),
                singleLine = true, cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                decorationBox = { inner ->
                    Box { if (amount.isEmpty()) Text("0", style = MaterialTheme.typography.displaySmall, color = c.textMuted); inner() }
                },
            )
            IconAction(Icons.Outlined.Mic, "Speak an expense", speak)
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DailyLogic.presets.forEach { p ->
                ChromiumChip(p.label, category == p.category, { category = p.category }, icon = categoryIcon(p.category))
            }
            val extra = state.expenseCategories().filter { cat -> DailyLogic.presets.none { it.category == cat } }
            if (category in extra && !more) ChromiumChip(category, true, {})
            if (more) extra.forEach { cat -> ChromiumChip(cat, category == cat, { category = cat }) }
            else if (extra.isNotEmpty()) ChromiumChip("More", false, { more = true }, icon = Icons.Outlined.ExpandMore)
        }
        ChromiumTextField(note, { note = it }, "Note (optional)")
        val yesterday = PlannerMath.addDays(state.today, -1)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumChip("Today", date == state.today, { date = state.today })
            ChromiumChip("Yesterday", date == yesterday, { date = yesterday })
            DateField("Date", date, compact = if (date == state.today || date == yesterday) "Pick date" else Labels.date(date)) { date = it }
        }
        if (state.accounts.size > 1) AccountPicker("Paid from", state.accounts, accountId) { accountId = it }
        else Caption("Paid from ${state.accounts.first().name}")
    }
}
