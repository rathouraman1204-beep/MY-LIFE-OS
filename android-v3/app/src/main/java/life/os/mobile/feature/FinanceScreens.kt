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
import androidx.compose.ui.Alignment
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
import life.os.mobile.core.designsystem.ChromiumChip
import life.os.mobile.core.designsystem.ChromiumDialog
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumKpi
import life.os.mobile.core.designsystem.ChromiumPageHeader
import life.os.mobile.core.designsystem.ChromiumProgressIndicator
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium

@Composable
fun TransactionsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val context = androidx.compose.ui.platform.LocalContext.current
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<TransactionEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var type by remember { mutableStateOf("expense") }
    var toAccount by remember { mutableStateOf(state.accounts.getOrNull(1)?.id.orEmpty()) }
    var spoken by remember { mutableStateOf("") }
    var spokenPreview by remember { mutableStateOf<String?>(null) }
    val speech = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        spoken = text
        spokenPreview = viewModel.previewSpokenExpense(text)
    }
    val exportPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(viewModel.exportTransactionsCsv().toByteArray()) }
    }
    val importPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (raw.isNotBlank()) viewModel.importTransactionsCsv(raw)
    }
    val rows = state.transactions.filter {
        (filter == "all" || it.type == filter) &&
            (query.isBlank() || it.description.contains(query, true) || it.category.contains(query, true))
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Transactions", "Ledger, filters, CSV import, and duplicate protection.", "Add", { adding = true }) }
        item { ChromiumTextField(query, { query = it }, "Search description or category") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all", "expense", "income", "transfer").forEach {
                    ChromiumChip(it.replaceFirstChar { ch -> ch.uppercase() }, filter == it, { filter = it }, Modifier.weight(1f))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChromiumButton("Import CSV", { importPicker.launch("text/*") }, Modifier.weight(1f), filled = false)
                ChromiumButton("Export CSV", { exportPicker.launch("life-os-transactions.csv") }, Modifier.weight(1f), filled = false)
            }
        }
        item {
            ChromiumButton("Speak expense", {
                val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say an expense, for example 120 lunch")
                }
                speech.launch(intent)
            }, Modifier.fillMaxWidth(), filled = false)
        }
        state.importMessage?.let { item { Text(it, color = colors.accent, fontSize = 12.sp) } }
        if (rows.isEmpty()) item { ChromiumEmptyState("No transactions", "Add a record or import CSV / a LIFE OS backup.", "Add") { adding = true } }
        items(rows, key = { it.id }) { tx ->
            ChromiumCard(onClick = { editing = tx }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tx.description, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                        Text("${tx.type} · ${tx.category} · ${tx.date}", color = colors.textMuted, fontSize = 12.sp)
                    }
                    Text(Money.format(if (tx.type == "expense") -tx.amountMinor else tx.amountMinor, currency), color = if (tx.type == "expense") colors.danger else colors.success, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    if (adding) {
        ChromiumDialog("Add transaction", onDismiss = { adding = false }) {
            ChromiumTextField(description, { description = it }, "Description")
            ChromiumTextField(amount, { amount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumTextField(category, { category = it }, "Category")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("expense", "income", "transfer").forEach { ChromiumChip(it, type == it, { type = it }, Modifier.weight(1f)) }
            }
            if (type == "transfer") {
                state.accounts.forEach { account -> ChromiumChip(account.name, toAccount == account.id, { toAccount = account.id }, Modifier.fillMaxWidth()) }
            }
            ChromiumButton("Save", {
                val from = state.accounts.firstOrNull()?.id ?: return@ChromiumButton
                viewModel.addMoneyFromAccount(type, amount, from, category, description, if (type == "transfer") toAccount else null)
                amount = ""; description = ""; adding = false
            }, Modifier.fillMaxWidth())
        }
    }
    editing?.let { tx ->
        var editAmount by remember(tx.id) { mutableStateOf((tx.amountMinor / 100.0).toString()) }
        var editDescription by remember(tx.id) { mutableStateOf(tx.description) }
        var editCategory by remember(tx.id) { mutableStateOf(tx.category) }
        var editDate by remember(tx.id) { mutableStateOf(tx.date) }
        var editNotes by remember(tx.id) { mutableStateOf(tx.notes.orEmpty()) }
        var editEssential by remember(tx.id) { mutableStateOf(tx.essentiality ?: "discretionary") }
        ChromiumDialog("Edit transaction", onDismiss = { editing = null }) {
            ChromiumTextField(editDescription, { editDescription = it }, "Description")
            ChromiumTextField(editAmount, { editAmount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumTextField(editCategory, { editCategory = it }, "Category")
            ChromiumTextField(editDate, { editDate = it }, "Date YYYY-MM-DD")
            ChromiumTextField(editNotes, { editNotes = it }, "Notes", singleLine = false)
            if (tx.type == "expense") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChromiumChip("Essential", editEssential == "essential", { editEssential = "essential" }, Modifier.weight(1f))
                    ChromiumChip("Discretionary", editEssential == "discretionary", { editEssential = "discretionary" }, Modifier.weight(1f))
                }
            }
            ChromiumButton("Save", {
                viewModel.saveTransaction(
                    tx.copy(
                        description = editDescription,
                        amountMinor = Money.parseToMinor(editAmount),
                        category = editCategory,
                        date = editDate.ifBlank { tx.date },
                        notes = editNotes.ifBlank { null },
                        essentiality = if (tx.type == "expense") editEssential else tx.essentiality,
                    ),
                )
                editing = null
            }, Modifier.fillMaxWidth())
            ChromiumButton("Delete", { viewModel.deleteTransaction(tx.id); editing = null }, Modifier.fillMaxWidth(), filled = false)
        }
    }
    if (spoken.isNotBlank()) {
        ChromiumDialog("Confirm spoken expense", onDismiss = { spoken = ""; spokenPreview = null }) {
            Text(spoken, color = LocalChromium.current.textPrimary)
            if (spokenPreview == null) {
                Text("Could not read one clear amount. Edit the words or add the expense manually.", color = LocalChromium.current.warning)
            } else {
                Text(spokenPreview!!, color = LocalChromium.current.accent)
                ChromiumButton("Save expense", {
                    viewModel.captureExpenseText(spoken)
                    spoken = ""
                    spokenPreview = null
                }, Modifier.fillMaxWidth())
            }
            ChromiumButton("Cancel", { spoken = ""; spokenPreview = null }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
fun AccountsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var name by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    val balances = FinanceMath.accountBalances(state.accounts, state.transactions)
    val total = balances.sumOf { it.balanceMinor }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Accounts", "Live balances. Transfers do not count as income or expense.", "Add", { adding = true }) }
        item { ChromiumKpi("Net worth", Money.format(total, currency), "${balances.size} active accounts") }
        if (balances.isEmpty()) item { ChromiumEmptyState("No accounts", "Add cash, bank, or wallet accounts.", "Add", { adding = true }) }
        items(balances, key = { it.account.id }) { row ->
            ChromiumCard {
                Text(row.account.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text(Money.format(row.balanceMinor, currency), color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("${row.account.type} · In ${Money.format(row.inflowsMinor, currency)} · Out ${Money.format(row.outflowsMinor, currency)}", color = colors.textMuted, fontSize = 12.sp)
                ChromiumButton("Archive", { viewModel.saveAccount(row.account.copy(isArchived = true)) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (adding) {
        ChromiumDialog("Add account", onDismiss = { adding = false }) {
            ChromiumTextField(name, { name = it }, "Account name")
            ChromiumTextField(opening, { opening = it }, "Opening balance", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumButton("Save", { viewModel.addAccount(name, "cash", opening); name = ""; opening = ""; adding = false }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun BudgetsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var category by remember { mutableStateOf(Defaults.expenseCategories.first()) }
    var limit by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    val statuses = FinanceMath.budgetStatuses(state.budgets, state.transactions, state.today.take(7), state.today)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Budgets", "Monthly limits and daily safe allowance.", "Set", { adding = true }) }
        if (statuses.isEmpty()) item { ChromiumEmptyState("No budgets this month", "Set a category limit to see daily safe allowance.", "Set budget") { adding = true } }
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
    if (adding) {
        ChromiumDialog("Set budget", onDismiss = { adding = false }) {
            ChromiumTextField(category, { category = it }, "Category")
            ChromiumTextField(limit, { limit = it }, "Monthly limit", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumButton("Save", { viewModel.saveBudget(category, limit); limit = ""; adding = false }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun EmiScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var editorOpen by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var calcLoanId by remember { mutableStateOf(state.loans.firstOrNull()?.id.orEmpty()) }
    var extra by remember { mutableStateOf("2000") }
    val analyses = state.loans.map { it to FinanceMath.analyzeLoan(it) }
    val monthlyEmi = analyses.filter { it.second.remainingInstallments == null || it.second.remainingInstallments!! > 0 }.sumOf { it.first.emiMinor }
    val knownOutstanding = analyses.mapNotNull { it.second.outstandingPrincipalMinor }.takeIf { values -> values.isNotEmpty() }?.sum()
    val selected = state.loans.find { it.id == calcLoanId } ?: state.loans.firstOrNull()
    val extraSim = selected?.let { FinanceMath.simulateExtraRepayment(it, Money.parseToMinor(extra)) }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            ChromiumPageHeader(
                title = "EMI & debt",
                subtitle = "Track installments, outstanding principal, and faster payoff.",
                action = "Add loan",
                onAction = { editingId = null; editorOpen = true },
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Monthly EMI", Money.format(monthlyEmi, currency), "${state.loans.size} loan(s)", Modifier.weight(1f))
                ChromiumKpi(
                    "Outstanding",
                    knownOutstanding?.let { Money.format(it, currency) } ?: "Incomplete",
                    if (analyses.any { !it.second.complete }) "Needs principal, rate, tenure" else "Known principal",
                    Modifier.weight(1f),
                )
            }
        }
        item { ChromiumKpi("Recorded payments", state.loanPayments.size.toString(), "Installment history on this phone") }
        if (state.loans.isEmpty()) {
            item { ChromiumEmptyState("No EMI or loan records", "Add a loan to see due day, remaining EMIs, and payoff math.", "Add loan") { editorOpen = true } }
        }
        items(analyses, key = { it.first.id }) { (loan, analysis) ->
            val payments = state.loanPayments.filter { it.loanId == loan.id }.sortedByDescending { it.paymentDate }
            ChromiumCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(loan.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text(
                            listOfNotNull(loan.lender, "Due day ${loan.paymentDay}", if (analysis.paidOff) "Paid off" else null).joinToString(" · "),
                            color = colors.textMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Text(Money.format(loan.emiMinor, currency), color = colors.accent, fontWeight = FontWeight.Bold)
                }
                if (loan.totalInstallments != null) {
                    Text("${loan.paidInstallments} / ${loan.totalInstallments} installments paid · ${analysis.progressPercent}%", color = colors.textSecondary, fontSize = 12.sp)
                    ChromiumProgressIndicator(analysis.progressPercent / 100f)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Metric("Remaining", analysis.remainingInstallments?.toString() ?: "Unknown", Modifier.weight(1f))
                    Metric("Ends", analysis.estimatedCompletionMonth ?: "Unknown", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Metric("Rate", loan.annualInterestRate?.let { "$it% p.a." } ?: "Not set", Modifier.weight(1f))
                    Metric("Outstanding", analysis.outstandingPrincipalMinor?.let { Money.format(it, currency) } ?: "Unavailable", Modifier.weight(1f))
                }
                analysis.totalRemainingPayableMinor?.let {
                    Text("Remaining payable ${Money.format(it, currency)}", color = colors.textSecondary)
                }
                if (analysis.complete) {
                    Text(
                        "Next EMI split: interest ${Money.format(analysis.nextInterestMinor ?: 0, currency)} · principal ${Money.format(analysis.nextPrincipalMinor ?: 0, currency)}",
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                    )
                } else {
                    Text(analysis.note, color = colors.warning, fontSize = 12.sp)
                }
                if (!analysis.paidOff) {
                    ChromiumButton("Log payment", { viewModel.recordLoanPayment(loan) }, Modifier.fillMaxWidth())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChromiumButton("Edit", { editingId = loan.id; editorOpen = true }, Modifier.weight(1f), filled = false)
                    ChromiumButton("Delete", { viewModel.deleteLoan(loan.id) }, Modifier.weight(1f), filled = false)
                }
                if (payments.isNotEmpty()) {
                    Text("Payment history", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    payments.take(6).forEach { payment ->
                        Text("${payment.paymentDate} · ${Money.format(payment.amountMinor, currency)}${payment.notes?.let { " · $it" } ?: ""}", color = colors.textMuted, fontSize = 12.sp)
                    }
                }
            }
        }
        if (selected != null) {
            item {
                ChromiumCard {
                    Text("Extra repayment calculator", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Live math only. Loan records stay unchanged.", color = colors.textMuted, fontSize = 12.sp)
                    state.loans.forEach { loan ->
                        ChromiumChip(loan.name, selected.id == loan.id, { calcLoanId = loan.id }, Modifier.fillMaxWidth())
                    }
                    ChromiumTextField(extra, { extra = it }, "Extra monthly payment", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (extraSim?.canSimulate == true) {
                        Metric("Baseline", "${extraSim.baselineMonths} months")
                        Metric("With extra", "${extraSim.newMonths} months")
                        Metric("Time saved", "${extraSim.monthsSaved} months")
                        Metric("Interest saved", Money.format(extraSim.interestSavedMinor, currency))
                    } else {
                        Text(extraSim?.reasonIfUnavailable ?: "Add principal, rate, and tenure to calculate payoff.", color = colors.warning, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (editorOpen) {
        LoanEditorDialog(
            loan = state.loans.find { it.id == editingId },
            today = state.today,
            onDismiss = { editorOpen = false; editingId = null },
            onSave = { draft ->
                viewModel.saveLoanDetails(
                    existingId = editingId,
                    name = draft.name,
                    lender = draft.lender,
                    emi = draft.emi,
                    principal = draft.principal,
                    rate = draft.rate,
                    tenure = draft.tenure,
                    paid = draft.paid,
                    startDate = draft.startDate,
                    paymentDay = draft.paymentDay,
                    notes = draft.notes,
                )
                editorOpen = false
                editingId = null
            },
        )
    }
}

private data class LoanDraft(
    val name: String,
    val lender: String,
    val emi: String,
    val principal: String,
    val rate: String,
    val tenure: String,
    val paid: String,
    val startDate: String,
    val paymentDay: String,
    val notes: String,
)

@Composable
private fun LoanEditorDialog(
    loan: life.os.mobile.core.database.LoanEntity?,
    today: String,
    onDismiss: () -> Unit,
    onSave: (LoanDraft) -> Unit,
) {
    var name by remember(loan?.id) { mutableStateOf(loan?.name.orEmpty()) }
    var lender by remember(loan?.id) { mutableStateOf(loan?.lender.orEmpty()) }
    var emi by remember(loan?.id) { mutableStateOf(loan?.emiMinor?.let { (it / 100.0).toString() }.orEmpty()) }
    var principal by remember(loan?.id) { mutableStateOf(loan?.principalMinor?.let { (it / 100.0).toString() }.orEmpty()) }
    var rate by remember(loan?.id) { mutableStateOf(loan?.annualInterestRate?.toString().orEmpty()) }
    var tenure by remember(loan?.id) { mutableStateOf(loan?.totalInstallments?.toString().orEmpty()) }
    var paid by remember(loan?.id) { mutableStateOf((loan?.paidInstallments ?: 0).toString()) }
    var startDate by remember(loan?.id) { mutableStateOf(loan?.startDate ?: today) }
    var paymentDay by remember(loan?.id) { mutableStateOf((loan?.paymentDay ?: 1).toString()) }
    var notes by remember(loan?.id) { mutableStateOf(loan?.notes.orEmpty()) }
    val estimated = FinanceMath.estimateEmi(Money.parseToMinor(principal), rate.toDoubleOrNull() ?: -1.0, tenure.toIntOrNull() ?: 0)
    ChromiumDialog(if (loan == null) "Add loan" else "Edit loan", onDismiss) {
        ChromiumTextField(name, { name = it }, "Loan name")
        ChromiumTextField(lender, { lender = it }, "Lender")
        ChromiumTextField(principal, { principal = it }, "Principal", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
        ChromiumTextField(rate, { rate = it }, "Annual interest %", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
        ChromiumTextField(tenure, { tenure = it }, "Total installments", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
        if (estimated != null) {
            Text("Estimated EMI ${Money.format(estimated)}", color = LocalChromium.current.accent, fontSize = 12.sp)
            ChromiumButton("Use estimated EMI", { emi = (estimated / 100.0).toString() }, Modifier.fillMaxWidth(), filled = false)
        }
        ChromiumTextField(emi, { emi = it }, "EMI amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
        ChromiumTextField(paid, { paid = it }, "Installments already paid", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
        ChromiumTextField(startDate, { startDate = it }, "Start date YYYY-MM-DD")
        ChromiumTextField(paymentDay, { paymentDay = it }, "Payment day", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
        ChromiumTextField(notes, { notes = it }, "Notes", singleLine = false)
        ChromiumButton("Save loan", {
            onSave(LoanDraft(name, lender, emi, principal, rate, tenure, paid, startDate, paymentDay, notes))
        }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = LocalChromium.current.textMuted, fontSize = 11.sp)
        Text(value, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun SavingsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var contributeId by remember { mutableStateOf<String?>(null) }
    var withdrawId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var monthly by remember { mutableStateOf("") }
    var targetDate by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Savings", "Goals, progress, and contributions.", "Add", { adding = true }) }
        if (state.savings.isEmpty()) item { ChromiumEmptyState("No savings goals", "Create a goal, then add contributions.", "Add", { adding = true }) }
        items(state.savings, key = { it.id }) { goal ->
            val history = state.contributions.filter { it.goalId == goal.id }
            ChromiumCard {
                Text(goal.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${Money.format(goal.currentSavedMinor, currency)} of ${Money.format(goal.targetAmountMinor, currency)} · ${FinanceMath.savingsProgress(goal)}%", color = colors.textSecondary)
                ChromiumProgressIndicator(FinanceMath.savingsProgress(goal).toFloat() / 100f)
                history.take(4).forEach { Text("${it.date} · ${Money.format(it.amountMinor, currency)}", color = colors.textMuted, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChromiumButton("Contribute", { contributeId = goal.id }, Modifier.weight(1f))
                    ChromiumButton("Withdraw", { withdrawId = goal.id }, Modifier.weight(1f), filled = false)
                    ChromiumButton("Edit", {
                        editingId = goal.id
                        name = goal.name
                        target = (goal.targetAmountMinor / 100.0).toString()
                        monthly = if (goal.monthlyTargetMinor > 0) (goal.monthlyTargetMinor / 100.0).toString() else ""
                        targetDate = goal.targetDate
                    }, Modifier.weight(1f), filled = false)
                }
                ChromiumButton("Delete", { viewModel.deleteSavings(goal.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (adding || editingId != null) {
        ChromiumDialog(if (editingId == null) "Add savings goal" else "Edit savings goal", onDismiss = { adding = false; editingId = null }) {
            ChromiumTextField(name, { name = it }, "Goal name")
            ChromiumTextField(target, { target = it }, "Target", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumTextField(monthly, { monthly = it }, "Monthly target", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumTextField(targetDate, { targetDate = it }, "Target date YYYY-MM-DD")
            ChromiumButton("Save", {
                val existing = state.savings.find { it.id == editingId }
                if (existing != null) {
                    viewModel.saveSavings(
                        existing.copy(
                            name = name,
                            targetAmountMinor = Money.parseToMinor(target),
                            monthlyTargetMinor = Money.parseToMinor(monthly),
                            targetDate = targetDate,
                        ),
                    )
                } else {
                    viewModel.addSavings(name, target)
                }
                name = ""; target = ""; monthly = ""; targetDate = ""; adding = false; editingId = null
            }, Modifier.fillMaxWidth())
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
    if (withdrawId != null) {
        ChromiumDialog("Withdraw savings", onDismiss = { withdrawId = null }) {
            ChromiumTextField(amount, { amount = it }, "Amount")
            ChromiumButton("Withdraw", {
                viewModel.withdrawSavings(withdrawId!!, amount)
                withdrawId = null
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
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Analytics", "This month’s spending by category.") }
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
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("What-if", "See how an extra monthly payment changes payoff.") }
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
