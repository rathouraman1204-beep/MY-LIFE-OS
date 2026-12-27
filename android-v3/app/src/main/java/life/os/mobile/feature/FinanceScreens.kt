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
    var fromAccount by remember { mutableStateOf(state.accounts.firstOrNull()?.id.orEmpty()) }
    var addDate by remember { mutableStateOf(state.today) }
    var addNotes by remember { mutableStateOf("") }
    var monthFilter by remember { mutableStateOf(state.today.take(7)) }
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
            (monthFilter.isBlank() || it.date.startsWith(monthFilter)) &&
            (query.isBlank() || it.description.contains(query, true) || it.category.contains(query, true) || it.notes.orEmpty().contains(query, true))
    }
    val flow = FinanceMath.monthlyCashFlow(state.transactions, monthFilter.ifBlank { state.today.take(7) })
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Transactions", "Ledger, filters, CSV import, and duplicate protection.", "Add", { adding = true }) }
        item { ChromiumTextField(query, { query = it }, "Search description, category, or notes") }
        item { ChromiumTextField(monthFilter, { monthFilter = it }, "Month YYYY-MM, blank for all dates") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Income", Money.format(flow.incomeMinor, currency), "Received", Modifier.weight(1f))
                ChromiumKpi("Spent", Money.format(flow.expenseMinor, currency), "This month", Modifier.weight(1f))
            }
        }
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
                    Text(
                        Money.format(if (tx.type == "expense") -tx.amountMinor else tx.amountMinor, currency),
                        color = when (tx.type) {
                            "expense" -> colors.danger
                            "transfer" -> colors.accent
                            else -> colors.success
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
    if (adding) {
        ChromiumDialog("Add transaction", onDismiss = { adding = false }) {
            ChromiumTextField(description, { description = it }, "Description")
            ChromiumTextField(amount, { amount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumTextField(category, { category = it }, "Category")
            ChromiumTextField(addDate, { addDate = it }, "Date YYYY-MM-DD")
            ChromiumTextField(addNotes, { addNotes = it }, "Notes", singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("expense", "income", "transfer").forEach { ChromiumChip(it, type == it, { type = it }, Modifier.weight(1f)) }
            }
            Text("Account", color = colors.textMuted, fontSize = 12.sp)
            state.accounts.forEach { account -> ChromiumChip(account.name, fromAccount == account.id, { fromAccount = account.id }, Modifier.fillMaxWidth()) }
            if (type == "transfer") {
                Text("To account", color = colors.textMuted, fontSize = 12.sp)
                state.accounts.filter { it.id != fromAccount }.forEach { account ->
                    ChromiumChip(account.name, toAccount == account.id, { toAccount = account.id }, Modifier.fillMaxWidth())
                }
            }
            ChromiumButton("Save", {
                if (fromAccount.isBlank()) return@ChromiumButton
                if (type == "transfer" && (toAccount.isBlank() || toAccount == fromAccount)) return@ChromiumButton
                viewModel.addMoneyFromAccount(type, amount, fromAccount, category, description, if (type == "transfer") toAccount else null, addDate, addNotes.ifBlank { null })
                amount = ""; description = ""; addNotes = ""; adding = false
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
    var type by remember { mutableStateOf("cash") }
    var institution by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var transferOpen by remember { mutableStateOf(false) }
    var fromId by remember { mutableStateOf(state.accounts.firstOrNull()?.id.orEmpty()) }
    var toId by remember { mutableStateOf(state.accounts.getOrNull(1)?.id.orEmpty()) }
    var transferAmount by remember { mutableStateOf("") }
    var transferDate by remember { mutableStateOf(state.today) }
    var transferNote by remember { mutableStateOf("") }
    val balances = FinanceMath.accountBalances(state.accounts, state.transactions)
    val total = balances.sumOf { it.balanceMinor }
    val archived = state.allAccounts.filter { it.isArchived }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Accounts", "Live balances, edits, and transfers.", "Add", { adding = true }) }
        item { ChromiumKpi("Net worth", Money.format(total, currency), "${balances.size} active accounts") }
        item { ChromiumButton("Transfer", { transferOpen = true }, Modifier.fillMaxWidth(), filled = false) }
        if (balances.isEmpty()) item { ChromiumEmptyState("No accounts", "Add cash, bank, or wallet accounts.", "Add", { adding = true }) }
        items(balances, key = { it.account.id }) { row ->
            ChromiumCard {
                Text(row.account.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text(Money.format(row.balanceMinor, currency), color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("${row.account.type}${row.account.institution?.let { " · $it" }.orEmpty()} · In ${Money.format(row.inflowsMinor, currency)} · Out ${Money.format(row.outflowsMinor, currency)}", color = colors.textMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChromiumButton("Edit", {
                        editingId = row.account.id
                        name = row.account.name
                        type = row.account.type
                        institution = row.account.institution.orEmpty()
                        opening = (row.account.openingBalanceMinor / 100.0).toString()
                    }, Modifier.weight(1f), filled = false)
                    ChromiumButton("Archive", { viewModel.saveAccount(row.account.copy(isArchived = true)) }, Modifier.weight(1f), filled = false)
                }
            }
        }
        if (archived.isNotEmpty()) {
            item { Text("Archived", color = colors.textMuted) }
            items(archived, key = { "arch-${it.id}" }) { account ->
                ChromiumCard {
                    Text(account.name, color = colors.textSecondary)
                    ChromiumButton("Restore", { viewModel.saveAccount(account.copy(isArchived = false)) }, Modifier.fillMaxWidth(), filled = false)
                }
            }
        }
    }
    if (adding || editingId != null) {
        ChromiumDialog(if (editingId == null) "Add account" else "Edit account", onDismiss = { adding = false; editingId = null }) {
            ChromiumTextField(name, { name = it }, "Account name")
            ChromiumTextField(institution, { institution = it }, "Institution")
            ChromiumTextField(opening, { opening = it }, "Opening balance", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("cash", "bank", "savings", "credit", "other").forEach { value ->
                    ChromiumChip(value, type == value, { type = value }, Modifier.weight(1f))
                }
            }
            ChromiumButton("Save", {
                val existing = state.allAccounts.find { it.id == editingId }
                if (existing != null) {
                    viewModel.saveAccount(existing.copy(name = name.trim(), type = type, institution = institution.ifBlank { null }, openingBalanceMinor = Money.parseToMinor(opening)))
                } else {
                    viewModel.addAccount(name, type, opening, institution)
                }
                name = ""; opening = ""; institution = ""; adding = false; editingId = null
            }, Modifier.fillMaxWidth())
        }
    }
    if (transferOpen) {
        ChromiumDialog("Transfer", onDismiss = { transferOpen = false }) {
            Text("From", color = colors.textMuted, fontSize = 12.sp)
            state.accounts.forEach { ChromiumChip(it.name, fromId == it.id, { fromId = it.id }, Modifier.fillMaxWidth()) }
            Text("To", color = colors.textMuted, fontSize = 12.sp)
            state.accounts.filter { it.id != fromId }.forEach { ChromiumChip(it.name, toId == it.id, { toId = it.id }, Modifier.fillMaxWidth()) }
            ChromiumTextField(transferAmount, { transferAmount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumTextField(transferDate, { transferDate = it }, "Date YYYY-MM-DD")
            ChromiumTextField(transferNote, { transferNote = it }, "Description")
            ChromiumButton("Save transfer", {
                viewModel.transfer(fromId, toId, transferAmount, transferDate, transferNote)
                transferOpen = false
                transferAmount = ""
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun BudgetsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    var category by remember { mutableStateOf(Defaults.expenseCategories.first()) }
    var limit by remember { mutableStateOf("") }
    var month by remember { mutableStateOf(state.today.take(7)) }
    var adding by remember { mutableStateOf(false) }
    val statuses = FinanceMath.budgetStatuses(state.budgets, state.transactions, month.ifBlank { state.today.take(7) }, state.today)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Budgets", "Monthly limits, total cap, and daily safe allowance.", "Set", { adding = true }) }
        item { ChromiumTextField(month, { month = it }, "Month YYYY-MM") }
        if (statuses.any { it.overspent }) item { Text("One or more budgets are over the limit.", color = colors.danger) }
        if (statuses.isEmpty()) item { ChromiumEmptyState("No budgets this month", "Set a category limit or an overall __TOTAL__ cap.", "Set budget") { adding = true } }
        items(statuses, key = { it.budget.id }) { status ->
            ChromiumCard {
                Text(if (status.budget.category == "__TOTAL__") "Overall cap" else status.budget.category, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${Money.format(status.spentMinor, currency)} of ${Money.format(status.budget.limitMinor, currency)}", color = colors.textSecondary)
                Text("Remaining ${Money.format(status.remainingMinor, currency)} · Daily safe allowance ${Money.format(status.dailyAllowanceMinor, currency)}", color = if (status.overspent) colors.danger else colors.accent)
                ChromiumProgressIndicator((status.utilizationPercent / 100.0).toFloat())
                ChromiumButton("Edit limit", { category = status.budget.category; limit = (status.budget.limitMinor / 100.0).toString(); adding = true }, Modifier.fillMaxWidth(), filled = false)
                ChromiumButton("Delete", { viewModel.deleteBudget(status.budget.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (adding) {
        ChromiumDialog("Set budget", onDismiss = { adding = false }) {
            ChromiumTextField(category, { category = it }, "Category or __TOTAL__")
            ChromiumTextField(limit, { limit = it }, "Monthly limit", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumButton("Save", { viewModel.saveBudget(category, limit, month); limit = ""; adding = false }, Modifier.fillMaxWidth())
            ChromiumButton("Overall cap", { category = "__TOTAL__" }, Modifier.fillMaxWidth(), filled = false)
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
                    linkedAccountId = draft.linkedAccountId,
                )
                editorOpen = false
                editingId = null
            },
            accounts = state.accounts,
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
    val linkedAccountId: String?,
)

@Composable
private fun LoanEditorDialog(
    loan: life.os.mobile.core.database.LoanEntity?,
    today: String,
    onDismiss: () -> Unit,
    onSave: (LoanDraft) -> Unit,
    accounts: List<life.os.mobile.core.database.AccountEntity>,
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
    var linkedAccountId by remember(loan?.id) { mutableStateOf(loan?.linkedAccountId) }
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
        Text("Paid from", color = LocalChromium.current.textMuted, fontSize = 12.sp)
        accounts.forEach { account ->
            ChromiumChip(account.name, linkedAccountId == account.id, { linkedAccountId = account.id }, Modifier.fillMaxWidth())
        }
        ChromiumButton("Save loan", {
            onSave(LoanDraft(name, lender, emi, principal, rate, tenure, paid, startDate, paymentDay, notes, linkedAccountId))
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
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Saved", Money.format(state.savings.sumOf { it.currentSavedMinor }, currency), "${state.savings.size} goals", Modifier.weight(1f))
                ChromiumKpi("Target", Money.format(state.savings.sumOf { it.targetAmountMinor }, currency), "Combined", Modifier.weight(1f))
            }
        }
        if (state.savings.isEmpty()) item { ChromiumEmptyState("No savings goals", "Create a goal, then add contributions.", "Add", { adding = true }) }
        items(state.savings, key = { it.id }) { goal ->
            val history = state.contributions.filter { it.goalId == goal.id }
            ChromiumCard {
                Text(goal.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${Money.format(goal.currentSavedMinor, currency)} of ${Money.format(goal.targetAmountMinor, currency)} · ${FinanceMath.savingsProgress(goal)}%", color = colors.textSecondary)
                ChromiumProgressIndicator(FinanceMath.savingsProgress(goal).toFloat() / 100f)
                val remaining = (goal.targetAmountMinor - goal.currentSavedMinor).coerceAtLeast(0)
                Text("Remaining ${Money.format(remaining, currency)}${if (goal.monthlyTargetMinor > 0) " · Monthly ${Money.format(goal.monthlyTargetMinor, currency)}" else ""}", color = colors.textMuted, fontSize = 12.sp)
                if (goal.targetDate.isNotBlank()) Text("Target date ${goal.targetDate}", color = colors.textMuted, fontSize = 12.sp)
                history.take(6).forEach {
                    val label = if (it.amountMinor < 0) "Withdrawal" else "Contribution"
                    Text("${it.date} · $label · ${Money.format(kotlin.math.abs(it.amountMinor), currency)}", color = colors.textMuted, fontSize = 12.sp)
                }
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
                    viewModel.addSavings(name, target, monthly, targetDate)
                }
                name = ""; target = ""; monthly = ""; targetDate = ""; adding = false; editingId = null
            }, Modifier.fillMaxWidth())
        }
    }
    if (contributeId != null) {
        ChromiumDialog("Savings contribution", onDismiss = { contributeId = null }) {
            ChromiumTextField(amount, { amount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            ChromiumButton("Save contribution", {
                viewModel.contributeSavings(contributeId!!, amount)
                contributeId = null
                amount = ""
            }, Modifier.fillMaxWidth())
        }
    }
    if (withdrawId != null) {
        ChromiumDialog("Withdraw savings", onDismiss = { withdrawId = null }) {
            ChromiumTextField(amount, { amount = it }, "Amount", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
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
    val month = state.today.take(7)
    val totals = FinanceMath.categoryTotals(state.transactions, month)
    val flow = FinanceMath.monthlyCashFlow(state.transactions, month)
    val max = totals.maxOfOrNull { it.second } ?: 1L
    val emi = state.loans.sumOf { it.emiMinor }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Analytics", "This month’s cash flow, savings rate, and category spend.") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Savings rate", "${flow.savingsRatePercent}%", "Surplus / income", Modifier.weight(1f))
                ChromiumKpi("EMI", Money.format(emi, currency), "Monthly obligation", Modifier.weight(1f))
            }
        }
        item { ChromiumKpi("Essential / discretionary", "${Money.format(flow.essentialMinor, currency)} / ${Money.format(flow.discretionaryMinor, currency)}", "This month") }
        item {
            val week = (6 downTo 0).map { offset ->
                val day = life.os.mobile.core.common.PlannerMath.addDays(state.today, -offset.toLong())
                day.takeLast(2) to state.transactions.filter { it.date == day && it.type == "expense" }.sumOf { it.amountMinor }
            }
            ChromiumCard {
                Text("Last 7 days", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                life.os.mobile.core.designsystem.ChromiumBarChart(week)
            }
        }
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
    var incomeDelta by remember { mutableStateOf("0") }
    var essentialDelta by remember { mutableStateOf("0") }
    var discretionaryDelta by remember { mutableStateOf("0") }
    val flow = FinanceMath.monthlyCashFlow(state.transactions, state.today.take(7))
    val emi = state.loans.filter { FinanceMath.analyzeLoan(it).remainingInstallments != 0 }.sumOf { it.emiMinor }
    val whatIf = FinanceMath.whatIfSurplus(
        flow.incomeMinor,
        flow.essentialMinor,
        flow.discretionaryMinor,
        emi,
        Money.parseToMinor(incomeDelta),
        essentialDelta.toIntOrNull() ?: 0,
        discretionaryDelta.toIntOrNull() ?: 0,
        Money.parseToMinor(extra),
    )
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("What-if", "Cash-flow scenario and extra EMI payoff. Nothing is saved.") }
        item {
            ChromiumTextField(incomeDelta, { incomeDelta = it }, "Income change")
            ChromiumTextField(essentialDelta, { essentialDelta = it }, "Essential spend change %")
            ChromiumTextField(discretionaryDelta, { discretionaryDelta = it }, "Discretionary spend change %")
            ChromiumTextField(extra, { extra = it }, "Extra monthly EMI payment")
            ChromiumKpi("Baseline surplus", Money.format(whatIf.first, currency), "This month")
            ChromiumKpi("Simulated surplus", Money.format(whatIf.second, currency), "After the changes")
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
