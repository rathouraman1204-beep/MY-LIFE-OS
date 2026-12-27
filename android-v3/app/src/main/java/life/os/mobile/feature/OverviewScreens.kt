package life.os.mobile.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.common.Money
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumChip
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumKpi
import life.os.mobile.core.designsystem.ChromiumPageHeader
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.core.navigation.Routes

@Composable
fun FinancialOverviewScreen(state: LifeOsUiState, go: (String) -> Unit) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val month = state.today.take(7)
    val flow = FinanceMath.monthlyCashFlow(state.transactions, month)
    val balances = FinanceMath.accountBalances(state.accounts, state.transactions)
    val budgets = FinanceMath.budgetStatuses(state.budgets, state.transactions, month, state.today)
    val totalBudget = budgets.find { it.budget.category == "__TOTAL__" }
    val emi = state.loans.filter { FinanceMath.analyzeLoan(it).remainingInstallments != 0 }.sumOf { it.emiMinor }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Financial overview", "Balances, this month, budget, savings, and recent ledger.", "Quick expense") { go(Routes.QuickExpense) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Balance", Money.format(balances.sumOf { it.balanceMinor }, currency), "${balances.size} accounts", Modifier.weight(1f))
                ChromiumKpi("Savings rate", "${flow.savingsRatePercent}%", "Surplus / income", Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Income", Money.format(flow.incomeMinor, currency), "Expected ${Money.format(flow.expectedIncomeMinor, currency)}", Modifier.weight(1f))
                ChromiumKpi("Spent", Money.format(flow.expenseMinor, currency), "EMI ${Money.format(emi, currency)}", Modifier.weight(1f))
            }
        }
        item {
            ChromiumCard {
                Text("Budget", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                if (totalBudget == null) Text("No overall cap this month.", color = colors.textMuted)
                else Text("Left ${Money.format(totalBudget.remainingMinor, currency)} · daily ${Money.format(totalBudget.dailyAllowanceMinor, currency)}", color = colors.textSecondary)
            }
        }
        if (balances.isEmpty()) item { ChromiumEmptyState("No accounts", "Add an account before recording money.", "Accounts") { go(Routes.Accounts) } }
        items(balances, key = { it.account.id }) { row ->
            ChromiumCard(onClick = { go(Routes.Accounts) }) {
                Text(row.account.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text(Money.format(row.balanceMinor, currency), color = colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        item { Text("Savings", color = colors.textPrimary, fontWeight = FontWeight.SemiBold) }
        if (state.savings.isEmpty()) item { Text("No savings goals.", color = colors.textMuted) }
        items(state.savings.take(3), key = { it.id }) { goal ->
            ChromiumCard(onClick = { go(Routes.Savings) }) {
                Text(goal.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${Money.format(goal.currentSavedMinor, currency)} of ${Money.format(goal.targetAmountMinor, currency)}", color = colors.textSecondary)
            }
        }
        item { Text("Recent transactions", color = colors.textPrimary, fontWeight = FontWeight.SemiBold) }
        if (state.transactions.isEmpty()) item { ChromiumEmptyState("No transactions", "Record the first expense or income.") }
        items(state.transactions.take(8), key = { "tx-${it.id}" }) { tx ->
            ChromiumCard(onClick = { go(Routes.Transactions) }) {
                Text(tx.description, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${tx.date} · ${Money.format(tx.amountMinor, currency)}", color = colors.textSecondary)
            }
        }
    }
}

@Composable
fun QuickExpenseScreen(state: LifeOsUiState, viewModel: LifeOsViewModel, go: (String) -> Unit) {
    val colors = LocalChromium.current
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Dining & Coffee") }
    var accountId by remember { mutableStateOf(state.accounts.firstOrNull { it.type == "bank" }?.id ?: state.accounts.firstOrNull()?.id.orEmpty()) }
    var date by remember { mutableStateOf(state.today) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumPageHeader("Quick expense", "Amount, category, account, and date.")
        if (state.accounts.isEmpty()) {
            ChromiumEmptyState("No account", "Add an account before saving an expense.", "Accounts") { go(Routes.Accounts) }
            return
        }
        ChromiumTextField(amount, { amount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Food" to "Dining & Coffee", "Petrol" to "Transport", "Other" to "General").forEach { (label, value) ->
                ChromiumChip(label, category == value, { category = value }, Modifier.weight(1f))
            }
        }
        ChromiumTextField(note, { note = it }, "Note")
        ChromiumTextField(date, { date = it }, "Date YYYY-MM-DD")
        state.accounts.forEach { account ->
            ChromiumChip(account.name, accountId == account.id, { accountId = account.id }, Modifier.fillMaxWidth())
        }
        error?.let { Text(it, color = colors.danger, fontSize = 13.sp) }
        ChromiumButton("Save expense", {
            error = when {
                Money.parseToMinor(amount) <= 0 -> "Enter one positive amount."
                accountId.isBlank() -> "Choose an account."
                !life.os.mobile.core.common.InputRules.isoDate(date) -> "Use a real date."
                else -> null
            }
            if (error == null) {
                viewModel.addMoneyFromAccount("expense", amount, accountId, category, note.ifBlank { category }, date = date)
                go(Routes.Transactions)
            }
        }, Modifier.fillMaxWidth())
    }
}
