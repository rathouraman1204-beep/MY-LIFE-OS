package life.os.mobile.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import life.os.mobile.core.common.Defaults
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.common.Money
import life.os.mobile.core.database.TransactionEntity
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumDialog
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumProgressIndicator
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium

@Composable
fun TransactionsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var filter by remember { mutableStateOf("all") }
    var editing by remember { mutableStateOf<TransactionEntity?>(null) }
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var type by remember { mutableStateOf("expense") }
    var toAccount by remember { mutableStateOf(state.accounts.getOrNull(1)?.id.orEmpty()) }
    val rows = state.transactions.filter { filter == "all" || it.type == filter }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all", "expense", "income", "transfer").forEach {
                    ChromiumButton(it, { filter = it }, Modifier.weight(1f), filled = filter == it)
                }
            }
        }
        item {
            ChromiumTextField(description, { description = it }, "Description")
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(amount, { amount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(category, { category = it }, "Category")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("expense", "income", "transfer").forEach { ChromiumButton(it, { type = it }, Modifier.weight(1f), filled = type == it) }
            }
            if (type == "transfer") {
                Spacer(Modifier.height(8.dp))
                state.accounts.forEach { account ->
                    ChromiumButton(account.name, { toAccount = account.id }, Modifier.fillMaxWidth(), filled = toAccount == account.id)
                }
            }
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add transaction", {
                val from = state.accounts.firstOrNull()?.id ?: return@ChromiumButton
                viewModel.addMoneyFromAccount(type, amount, from, category, description, if (type == "transfer") toAccount else null)
                amount = ""; description = ""
            }, Modifier.fillMaxWidth())
        }
        if (rows.isEmpty()) item { ChromiumEmptyState("No transactions", "Add one above or import a backup.") }
        items(rows, key = { it.id }) { tx ->
            ChromiumCard(onClick = { editing = tx }) {
                Text(tx.description, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${tx.type} · ${tx.category} · ${tx.date}", color = colors.textMuted, fontSize = 12.sp)
                Text(Money.format(if (tx.type == "expense") -tx.amountMinor else tx.amountMinor, currency), color = if (tx.type == "expense") colors.danger else colors.success)
            }
        }
    }
    editing?.let { tx ->
        var editAmount by remember(tx.id) { mutableStateOf((tx.amountMinor / 100.0).toString()) }
        var editDescription by remember(tx.id) { mutableStateOf(tx.description) }
        ChromiumDialog("Edit transaction", onDismiss = { editing = null }) {
            ChromiumTextField(editDescription, { editDescription = it }, "Description")
            ChromiumTextField(editAmount, { editAmount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumButton("Save", {
                viewModel.saveTransaction(tx.copy(description = editDescription, amountMinor = Money.parseToMinor(editAmount)))
                editing = null
            }, Modifier.fillMaxWidth())
            ChromiumButton("Delete", { viewModel.deleteTransaction(tx.id); editing = null }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
fun AccountsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var name by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf("") }
    val balances = FinanceMath.accountBalances(state.accounts, state.transactions)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(name, { name = it }, "Account name")
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(opening, { opening = it }, "Opening balance", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add account", { viewModel.addAccount(name, "cash", opening); name = ""; opening = "" }, Modifier.fillMaxWidth())
        }
        items(balances, key = { it.account.id }) { row ->
            ChromiumCard {
                Text(row.account.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text(Money.format(row.balanceMinor, currency), color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("In ${Money.format(row.inflowsMinor, currency)} · Out ${Money.format(row.outflowsMinor, currency)}", color = colors.textMuted, fontSize = 12.sp)
                ChromiumButton("Archive", { viewModel.saveAccount(row.account.copy(isArchived = true)) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
}

@Composable
fun BudgetsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var category by remember { mutableStateOf(Defaults.expenseCategories.first()) }
    var limit by remember { mutableStateOf("") }
    val statuses = FinanceMath.budgetStatuses(state.budgets, state.transactions, state.today.take(7), state.today)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(category, { category = it }, "Category")
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(limit, { limit = it }, "Monthly limit", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Save budget", { viewModel.saveBudget(category, limit); limit = "" }, Modifier.fillMaxWidth())
        }
        if (statuses.isEmpty()) item { ChromiumEmptyState("No budgets this month", "Set a category limit to see daily safe allowance.") }
        items(statuses, key = { it.budget.id }) { status ->
            ChromiumCard {
                Text(status.budget.category, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${Money.format(status.spentMinor, currency)} of ${Money.format(status.budget.limitMinor, currency)}", color = colors.textSecondary)
                Text("Daily safe allowance ${Money.format(status.dailyAllowanceMinor, currency)}", color = colors.accent)
                ChromiumProgressIndicator((status.utilizationPercent / 100.0).toFloat())
                ChromiumButton("Delete", { viewModel.deleteBudget(status.budget.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
}

@Composable
fun EmiScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var name by remember { mutableStateOf("") }
    var emi by remember { mutableStateOf("") }
    var principal by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("") }
    var tenure by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(name, { name = it }, "Loan name")
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(emi, { emi = it }, "EMI", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(principal, { principal = it }, "Principal (optional)")
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(rate, { rate = it }, "Annual interest % (optional)")
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(tenure, { tenure = it }, "Total installments (optional)")
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add loan", { viewModel.addLoan(name, emi, principal, rate, tenure); name = ""; emi = "" }, Modifier.fillMaxWidth())
        }
        items(state.loans, key = { it.id }) { loan ->
            val analysis = FinanceMath.analyzeLoan(loan)
            ChromiumCard {
                Text(loan.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("EMI ${Money.format(loan.emiMinor, currency)} · paid ${loan.paidInstallments}", color = colors.textSecondary)
                Text(analysis.note, color = colors.textMuted, fontSize = 12.sp)
                analysis.outstandingPrincipalMinor?.let { Text("Outstanding ${Money.format(it, currency)}", color = colors.accent) }
                ChromiumButton("Record installment", { viewModel.recordLoanPayment(loan) }, Modifier.fillMaxWidth())
                ChromiumButton("Edit", { editingId = loan.id; name = loan.name; emi = (loan.emiMinor / 100.0).toString() }, Modifier.fillMaxWidth(), filled = false)
                ChromiumButton("Delete", { viewModel.deleteLoan(loan.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    val editing = state.loans.find { it.id == editingId }
    if (editing != null) {
        ChromiumDialog("Edit loan", onDismiss = { editingId = null }) {
            ChromiumTextField(name, { name = it }, "Loan name")
            ChromiumTextField(emi, { emi = it }, "EMI")
            ChromiumButton("Save", {
                viewModel.saveLoan(editing.copy(name = name, emiMinor = Money.parseToMinor(emi)))
                editingId = null
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun SavingsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var contributeId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(name, { name = it }, "Goal name")
            Spacer(Modifier.height(8.dp))
            ChromiumTextField(target, { target = it }, "Target", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add savings goal", { viewModel.addSavings(name, target); name = ""; target = "" }, Modifier.fillMaxWidth())
        }
        items(state.savings, key = { it.id }) { goal ->
            ChromiumCard {
                Text(goal.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${Money.format(goal.currentSavedMinor, currency)} of ${Money.format(goal.targetAmountMinor, currency)}", color = colors.textSecondary)
                ChromiumProgressIndicator(FinanceMath.savingsProgress(goal).toFloat() / 100f)
                ChromiumButton("Contribute", { contributeId = goal.id }, Modifier.fillMaxWidth())
                ChromiumButton("Delete", { viewModel.deleteSavings(goal.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (contributeId != null) {
        ChromiumDialog("Savings contribution", onDismiss = { contributeId = null }) {
            ChromiumTextField(amount, { amount = it }, "Amount")
            ChromiumButton("Save contribution", {
                viewModel.contributeSavings(contributeId!!, amount)
                contributeId = null
                amount = ""
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun AnalyticsScreen(state: LifeOsUiState) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val totals = FinanceMath.categoryTotals(state.transactions, state.today.take(7))
    val max = totals.maxOfOrNull { it.second } ?: 1L
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (totals.isEmpty()) item { ChromiumEmptyState("No spending this month", "Add expenses to see category totals.") }
        items(totals) { (category, amount) ->
            ChromiumCard {
                Text(category, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text(Money.format(amount, currency), color = colors.textSecondary)
                ChromiumProgressIndicator(amount / max.toFloat())
            }
        }
    }
}

@Composable
fun SimulatorScreen(state: LifeOsUiState) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var extra by remember { mutableStateOf("1000") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(extra, { extra = it }, "Extra monthly payment")
            Text("Scenarios are calculated live and are not saved.", color = colors.textMuted, fontSize = 12.sp)
        }
        if (state.loans.isEmpty()) item { ChromiumEmptyState("No loans", "Add a loan with principal, rate, and tenure to simulate extra payments.") }
        items(state.loans, key = { it.id }) { loan ->
            val result = FinanceMath.simulateExtraRepayment(loan, Money.parseToMinor(extra))
            ChromiumCard {
                Text(loan.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                if (!result.canSimulate) Text(result.reasonIfUnavailable ?: "", color = colors.warning)
                else {
                    Text("Months saved: ${result.monthsSaved}", color = colors.textSecondary)
                    Text("Interest saved ${Money.format(result.interestSavedMinor, currency)}", color = colors.success)
                }
            }
        }
    }
}
