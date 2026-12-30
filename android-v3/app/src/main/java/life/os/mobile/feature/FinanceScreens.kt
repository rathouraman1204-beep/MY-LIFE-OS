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
import java.time.YearMonth

private val IncomeSources = listOf("salary", "freelance", "side_business", "bonus", "other")

fun incomeCategory(source: String) = if (source == "other") "Other income" else Labels.of(source)

@Composable
fun TransactionsScreen(state: LifeOsUiState, vm: LifeOsViewModel, initialAccount: String? = null) {
    val c = LocalChromium.current
    var month by rememberSaveable { mutableStateOf(if (initialAccount != null) "" else state.month) }
    var type by rememberText("all")
    var account by rememberText(initialAccount ?: "")
    var category by rememberText("")
    var query by rememberText("")
    var filters by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var csv by remember { mutableStateOf<String?>(null) }
    val pickCsv = rememberTextPicker { csv = it }
    val saveCsv = rememberTextSaver("text/csv") { vm.exportTransactionsCsv() }

    val rows = remember(state.transactions, month, type, account, category, query) {
        state.transactions.filter {
            (month.isEmpty() || it.date.startsWith(month)) && (type == "all" || it.type == type) &&
                (account.isEmpty() || it.accountId == account || it.toAccountId == account) &&
                (category.isEmpty() || it.category == category) &&
                (query.isBlank() || it.description.contains(query, true) || it.category.contains(query, true) ||
                    (!DailyLogic.isInternalNote(it.notes) && it.notes.orEmpty().contains(query, true)))
        }
    }
    val flow = FinanceMath.monthlyCashFlow(rows, "")
    val active = listOf(account, category).count { it.isNotEmpty() }

    AddScreen("Add", if (state.transactions.isEmpty()) null else ({ adding = true })) {
        if (state.transactions.isEmpty()) {
            item { EmptyState(Icons.AutoMirrored.Outlined.ReceiptLong, "No transactions yet", "Record what you spend and earn to see your balances and habits.", "Add transaction") { adding = true } }
            item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LinkButton("Import from CSV", pickCsv) } }
            return@AddScreen
        }
        item {
            if (month.isEmpty()) Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Title("All time", Modifier.weight(1f))
                LinkButton("Show by month", { month = state.month })
            } else MonthSwitcher(month, state.month) { month = it }
        }
        item {
            ChromiumCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat("Income", state.money(flow.incomeMinor), Modifier.weight(1f), c.success)
                    Stat("Spent", state.money(flow.expenseMinor), Modifier.weight(1f))
                    Stat("Net", state.money(flow.surplusMinor), Modifier.weight(1f), if (flow.surplusMinor < 0) c.danger else null)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ChromiumSearchBar(query, { query = it }, "Search transactions") }
                IconAction(Icons.Outlined.FilterList, "Filters", { filters = true }, if (active > 0) c.accent else null)
                MoreMenu("More options", "Import CSV" to pickCsv, "Export CSV" to { saveCsv("life-os-transactions.csv") })
            }
        }
        item {
            FilterRow(listOf("all", "expense", "income", "transfer"), type, { if (it == "income") "Income" else if (it == "all") "All" else Labels.of(it) + "s" }) { type = it }
        }
        if (active > 0) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (account.isNotEmpty()) ChromiumChip(state.accountName(account), true, { account = "" }, icon = Icons.Outlined.Close)
                if (category.isNotEmpty()) ChromiumChip(category, true, { category = "" }, icon = Icons.Outlined.Close)
            }
        }
        if (rows.isEmpty()) item {
            val filtered = active > 0 || type != "all" || query.isNotBlank()
            EmptyState(Icons.Outlined.SearchOff, "Nothing here",
                if (filtered) "No transactions match these filters." else "No transactions in ${Labels.month(month)}.",
                if (filtered) "Clear filters" else "Show all time") {
                if (filtered) { type = "all"; account = ""; category = ""; query = "" } else month = ""
            }
        }
        rows.groupBy { it.date }.forEach { (date, list) ->
            item(key = date) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.padding(horizontal = 4.dp)) {
                        FieldLabel(Labels.relative(date, state.today))
                        Spacer(Modifier.weight(1f))
                        val spent = DailyLogic.spentOn(list, date)
                        if (spent > 0) Caption("${state.money(spent)} spent")
                    }
                    Rows(list) { tx -> TransactionRow(state, tx, showDate = false) { editing = tx.id } }
                }
            }
        }
    }

    if (filters) AppSheet("Filters", { filters = false }) {
        Choices("Account", listOf("") + state.allAccounts.map { it.id }, account, { if (it.isEmpty()) "All accounts" else state.accountName(it) }) { account = it }
        Choices("Category", listOf("") + state.transactions.map { it.category }.distinct().sorted(), category, { it.ifEmpty { "All categories" } }) { category = it }
        Choices("Period", listOf(false, true), month.isEmpty(), { if (it) "All time" else "One month" }) { month = if (it) "" else month.ifEmpty { state.month } }
        PrimaryButton("Show ${Labels.count(rows.size, "transaction")}") { filters = false }
    }
    if (adding) TransactionSheet(state, vm, null, accountId = initialAccount) { adding = false }
    state.transactions.find { it.id == editing }?.let { TransactionSheet(state, vm, it) { editing = null } }
    csv?.let { raw -> CsvImportSheet(state, vm, raw) { csv = null } }
}

@Composable
private fun CsvImportSheet(state: LifeOsUiState, vm: LifeOsViewModel, raw: String, onClose: () -> Unit) {
    val parsed = remember(raw) { CsvLedger.parse(raw) }
    val unmatched = parsed.validRows.count { r -> state.accounts.none { it.name.equals(r.accountName, true) } }
    var fallback by rememberText(DailyLogic.defaultAccount(state.accounts, state.device.lastAccountId))
    if (parsed.validRows.isEmpty() || state.accounts.isEmpty()) {
        AppSheet("Can't import this file", onClose) {
            Body(if (state.accounts.isEmpty()) "Add an account before importing transactions." else "No usable rows were found. The file needs Date (YYYY-MM-DD), Description, and Amount columns.")
            parsed.errors.take(3).forEach { Caption(it) }
            PrimaryButton("Close", onClick = onClose)
        }
        return
    }
    FormSheet("Import CSV", onClose, "Import ${Labels.count(parsed.validRows.size, "row")}", { null }, { vm.importTransactionsCsv(raw, fallback) }) {
        Body("Rows that are already in your ledger will be skipped.")
        if (parsed.errors.isNotEmpty()) {
            Banner("${Labels.count(parsed.errors.size, "row")} can't be read and will be skipped.", "warn")
            parsed.errors.take(3).forEach { Caption(it) }
        }
        if (unmatched > 0) AccountPicker("Account for ${Labels.count(unmatched, "row")} without a matching account", state.accounts, fallback) { fallback = it }
    }
}

/** Adds or edits an expense, income, or transfer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionSheet(state: LifeOsUiState, vm: LifeOsViewModel, tx: TransactionEntity?, initialType: String = "expense", accountId: String? = null, onClose: () -> Unit) {
    val payment = tx?.let { t -> state.loanPayments.find { it.transactionId == t.id } }
    val contribution = tx?.let { t -> state.contributions.find { it.transactionId == t.id } }
    if (tx != null && (payment != null || contribution != null)) {
        LinkedTransactionSheet(state, vm, tx, payment, contribution, onClose)
        return
    }
    var type by rememberText(tx?.type ?: initialType)
    var addingAccount by rememberSaveable { mutableStateOf(false) }
    if (addingAccount) {
        AccountSheet(state, vm, null) { addingAccount = false }
        return
    }
    val accounts = state.allAccounts.filter { !it.isArchived || it.id == tx?.accountId || it.id == tx?.toAccountId }
    if (accounts.isEmpty() || (type == "transfer" && accounts.size < 2)) {
        AppSheet(if (type == "transfer") "Transfer" else "Add ${type}", onClose) {
            EmptyState(Icons.Outlined.SwapHoriz,
                if (accounts.isEmpty()) "Add an account first" else "You need a second account",
                if (accounts.isEmpty()) "Every transaction belongs to an account." else "A transfer moves money between two of your accounts, such as from your bank to cash. You only have ${accounts.first().name}.",
                "Add account") { addingAccount = true }
        }
        return
    }
    val start = tx?.accountId ?: accountId?.takeIf { id -> accounts.any { it.id == id } } ?: DailyLogic.defaultAccount(accounts, state.device.lastAccountId)
    var amount by rememberText(moneyInput(tx?.amountMinor))
    var description by rememberText(tx?.description.orEmpty())
    var from by rememberText(start)
    var to by rememberText(tx?.toAccountId ?: accounts.firstOrNull { it.id != start }?.id.orEmpty())
    var category by rememberText(if (tx?.type == "expense") tx.category else "General")
    var custom by rememberText("")
    var addingCategory by rememberSaveable { mutableStateOf(false) }
    var essentiality by rememberText(tx?.essentiality ?: DailyLogic.defaultEssentiality(category))
    var source by rememberText(tx?.incomeSource ?: "salary")
    var status by rememberText(tx?.incomeStatus ?: "received")
    var date by rememberText(tx?.date ?: state.today)
    var notes by rememberText(tx?.notes.orEmpty())
    val managed = tx != null && SalaryLedger.isManagedSalary(tx)
    val finalCategory = when (type) {
        "expense" -> if (addingCategory) custom.trim() else category
        "income" -> if (tx?.type == "income" && tx.incomeSource == source) tx.category else incomeCategory(source)
        else -> if (tx?.type == "transfer") tx.category else "Transfer"
    }
    val title = if (tx != null) "Edit ${tx.type}" else if (type == "transfer") "Transfer" else "Add $type"

    FormSheet(title, onClose, if (tx != null) "Save changes" else "Save $type", validate = {
        requireAll(
            DailyLogic.validAmount(amount) to AmountError,
            (finalCategory.isNotEmpty()) to "Enter a category name.",
            accounts.any { it.id == from } to "Choose an account.",
            (type != "transfer" || (to != from && accounts.any { it.id == to })) to "Choose a different account to transfer to.",
            (type != "income" || !managed || date.take(7) == tx!!.date.take(7)) to "Keep this salary in ${Labels.month(tx?.date?.take(7).orEmpty())}. Record other months in Work.",
        )
    }, onSave = {
        val now = LifeOsTime.nowIso()
        val minor = Money.parseToMinor(amount)
        val base = tx ?: TransactionEntity(newId(), type, minor, from, null, finalCategory, null, null, date, now, "", null, false, "none", null, null, null, false, now, now)
        vm.storeTransaction(base.copy(
            type = type, amountMinor = minor, accountId = from, toAccountId = if (type == "transfer") to else null,
            category = finalCategory, date = date, notes = notes.orNull(),
            description = when {
                managed -> if (status == "expected") SalaryLedger.ExpectedDescription else SalaryLedger.ReceivedDescription
                else -> description.trim().ifBlank { finalCategory }
            },
            essentiality = if (type == "expense") essentiality else null,
            incomeSource = if (type == "income") source else null,
            incomeStatus = if (type == "income") status else null,
            expectedAmountMinor = when {
                type != "income" -> null
                status == "expected" -> minor
                else -> tx?.expectedAmountMinor
            },
        ), tx == null)
    }) {
        if (tx == null && initialType == "expense") Segmented(listOf("expense", "income", "transfer"), type) { type = it }
        AmountField(amount, { amount = it }, state.currency)
        if (managed) Caption("This is your salary for ${Labels.month(tx!!.date.take(7))}. Changes here also show in Work.")
        else ChromiumTextField(description, { description = it }, "Description (optional)")
        when (type) {
            "expense" -> {
                Column {
                    FieldLabel("Category")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        withCurrent(state.expenseCategories(), tx?.category?.takeIf { tx.type == "expense" }).forEach { cat ->
                            ChromiumChip(cat, !addingCategory && category == cat, {
                                addingCategory = false; category = cat
                                if (tx == null) essentiality = DailyLogic.defaultEssentiality(cat)
                            })
                        }
                        if (tx == null) ChromiumChip("New", addingCategory, { addingCategory = true }, icon = Icons.Outlined.Add)
                    }
                }
                if (addingCategory) ChromiumTextField(custom, { custom = it }, "New category name")
                Segmented(listOf("essential", "discretionary"), essentiality, { if (it == "essential") "Need" else "Want" }) { essentiality = it }
            }
            "income" -> {
                if (!managed) Choices("Source", withCurrent(IncomeSources, tx?.incomeSource), source) { source = it }
                Segmented(listOf("received", "expected"), status) { status = it }
                if (status == "expected") Caption("Expected income doesn't change your balance until you mark it received.")
            }
            else -> Caption("Transfers move money between your accounts and don't count as spending.")
        }
        AccountPicker(when (type) { "income" -> "Received in"; "transfer" -> "From"; else -> "Paid from" }, accounts, from) {
            from = it
            if (to == it) to = accounts.firstOrNull { a -> a.id != it }?.id.orEmpty()
        }
        if (type == "transfer") AccountPicker("To", accounts.filter { it.id != from }, to) { to = it }
        DateField("Date", date) { date = it }
        NotesField(notes, { notes = it })
        if (tx != null) DeleteButton("Delete transaction", "${state.money(tx.amountMinor)} will be removed and your balances updated.") {
            vm.deleteTransaction(tx.id); onClose()
        }
    }
}

@Composable
private fun LinkedTransactionSheet(state: LifeOsUiState, vm: LifeOsViewModel, tx: TransactionEntity, payment: LoanPaymentEntity?, contribution: SavingsContributionEntity?, onClose: () -> Unit) {
    val actions = LocalActions.current
    val owner = if (payment != null) state.loans.find { it.id == payment.loanId }?.name ?: "a loan"
    else state.savings.find { it.id == contribution?.goalId }?.name ?: "savings"
    AppSheet(tx.description, onClose) {
        Amount(state.money(tx.amountMinor), large = true)
        KeyValue("Date", Labels.date(tx.date))
        if (tx.type == "transfer") {
            KeyValue("From", state.accountName(tx.accountId))
            KeyValue("To", state.accountName(tx.toAccountId))
        } else KeyValue("Paid from", state.accountName(tx.accountId))
        Banner("This entry is linked to $owner. To change it, delete it and record it again there.")
        PrimaryButton(if (payment != null) "Open Loans & EMI" else "Open Savings") {
            onClose(); actions.go(if (payment != null) Routes.Emi else Routes.Savings)
        }
        DeleteButton("Delete transaction", if (payment != null) "This EMI payment will be removed and $owner will show one fewer paid installment."
        else "This will reverse ${state.money(kotlin.math.abs(contribution!!.amountMinor))} in $owner and in both accounts.") {
            vm.deleteTransaction(tx.id); onClose()
        }
    }
}

@Composable
fun AccountsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var transferFrom by rememberSaveable { mutableStateOf<String?>(null) }
    var archiving by remember { mutableStateOf<AccountEntity?>(null) }
    val balances = FinanceMath.accountBalances(state.accounts, state.transactions)
    val archived = state.allAccounts.filter { it.isArchived }

    AddScreen("Add account", if (balances.isEmpty()) null else ({ adding = true })) {
        if (balances.isEmpty()) item {
            EmptyState(Icons.Outlined.AccountBalanceWallet, "No accounts", "Add the cash, bank, and card accounts you use.", "Add account") { adding = true }
        } else {
            item {
                HeroCard {
                    HeroHeader("Total across ${Labels.count(balances.size, "account")}", state.money(balances.sumOf { it.balanceMinor }))
                    HeroButton("Transfer money", Icons.Outlined.SwapHoriz, Modifier.fillMaxWidth()) { transferFrom = "" }
                }
            }
            item {
                Rows(balances) { b ->
                    ListRow(b.account.name, listOfNotNull(Labels.of(b.account.type).takeIf { !it.equals(b.account.name, true) }, b.account.institution).joinToString(" · "), accountIcon(b.account.type), onClick = { open = b.account.id }) {
                        Amount(state.money(b.balanceMinor), color = if (b.balanceMinor < 0) c.danger else null)
                    }
                }
            }
        }
        if (archived.isNotEmpty()) item {
            Section("Archived") {
                Rows(archived) { a -> ListRow(a.name, Labels.of(a.type), accountIcon(a.type), c.textMuted) { LinkButton("Restore", { vm.saveAccount(a.copy(isArchived = false), "Account restored") }) } }
            }
        }
    }
    balances.find { it.account.id == open }?.let { b ->
        AppSheet(b.account.name, { open = null }) {
            Amount(state.money(b.balanceMinor), large = true)
            KeyValue("Opening balance", state.money(b.account.openingBalanceMinor))
            KeyValue("Money in", state.money(b.inflowsMinor), c.success)
            KeyValue("Money out", state.money(b.outflowsMinor))
            PrimaryButton("View transactions") { open = null; actions.openTransactions(b.account.id) }
            FieldPair(
                { m -> ChromiumButton("Transfer", { open = null; transferFrom = b.account.id }, m, filled = false) },
                { m -> ChromiumButton("Edit", { open = null; editing = b.account.id }, m, filled = false) },
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LinkButton("Archive account", { open = null; archiving = b.account }) }
        }
    }
    archiving?.let { a ->
        ConfirmDialog("Archive ${a.name}?", "It will be hidden and left out of your total balance. Its transactions are kept, and you can restore it any time.", "Archive", false, { archiving = null }) {
            vm.saveAccount(a.copy(isArchived = true), "Account archived")
        }
    }
    if (adding) AccountSheet(state, vm, null) { adding = false }
    state.accounts.find { it.id == editing }?.let { AccountSheet(state, vm, it) { editing = null } }
    transferFrom?.let { TransactionSheet(state, vm, null, "transfer", it.ifEmpty { null }) { transferFrom = null } }
}

@Composable
fun AccountSheet(state: LifeOsUiState, vm: LifeOsViewModel, account: AccountEntity?, onClose: () -> Unit) {
    var name by rememberText(account?.name.orEmpty())
    var type by rememberText(account?.type ?: "bank")
    var institution by rememberText(account?.institution.orEmpty())
    var opening by rememberText(moneyInput(account?.openingBalanceMinor))
    FormSheet(if (account == null) "Add account" else "Edit account", onClose, "Save account", {
        requireAll(
            name.isNotBlank() to "Enter an account name.",
            state.allAccounts.none { it.id != account?.id && it.name.equals(name.trim(), true) } to "You already have an account with that name.",
            DailyLogic.validSignedAmount(opening) to "Enter a valid opening balance.",
        )
    }, {
        val now = LifeOsTime.nowIso()
        val base = account ?: AccountEntity(newId(), "", type, null, 0, "#C4AAF2", false, false, now, now)
        vm.saveAccount(base.copy(name = name.trim(), type = type, institution = institution.orNull(), openingBalanceMinor = Money.parseToMinor(opening)))
    }) {
        ChromiumTextField(name, { name = it }, "Account name")
        Choices("Type", withCurrent(listOf("bank", "cash", "savings", "credit", "other"), account?.type), type) { type = it }
        ChromiumTextField(opening, { opening = it }, "Opening balance (${DailyLogic.currencySymbol(state.currency)})",
            supporting = if (type == "credit") "Use a minus sign for money you owe, like -5000." else "What was in the account before you started tracking.")
        ChromiumTextField(institution, { institution = it }, "Bank or provider (optional)")
    }
}

@Composable
fun BudgetsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var month by rememberText(state.month)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val statuses = FinanceMath.budgetStatuses(state.budgets, state.transactions, month, state.today).sortedByDescending { it.budget.category == "__TOTAL__" }
    val previous = YearMonth.parse(month).minusMonths(1).toString()
    val over = statuses.count { it.overspent }

    AddScreen("Set budget", if (statuses.isEmpty()) null else ({ adding = true })) {
        item { MonthSwitcher(month, state.month) { month = it } }
        if (statuses.isEmpty()) {
            item { EmptyState(Icons.Outlined.PieChart, "No budget for ${Labels.month(month)}", "Set a limit for the whole month or for single categories.", "Set budget") { adding = true } }
            if (state.budgets.any { it.month == previous }) item {
                ChromiumButton("Copy budgets from ${Labels.month(previous)}", { vm.copyBudgets(previous, month) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
        if (over > 0) item { Banner("${Labels.count(over, "budget")} over the limit.", "bad", Icons.Outlined.WarningAmber) }
        items(statuses, key = { it.budget.id }) { s ->
            val tint = when { s.overspent -> c.danger; s.utilizationPercent >= 85 -> c.warning; else -> c.accent }
            val total = s.budget.category == "__TOTAL__"
            ChromiumCard(onClick = { editing = s.budget.id }) {
                CardHeader(Labels.of(s.budget.category), "${state.money(s.spentMinor)} of ${state.money(s.budget.limitMinor)}",
                    if (total) Icons.Outlined.PieChart else categoryIcon(s.budget.category), tint) { Amount(Labels.percent(s.utilizationPercent), color = tint) }
                ChromiumProgressIndicator((s.utilizationPercent / 100).toFloat(), color = tint)
                Caption(when {
                    s.overspent -> "${state.money(-s.remainingMinor)} over"
                    month == state.month -> "${state.money(s.remainingMinor)} left · about ${state.money(s.dailyAllowanceMinor / 100 * 100)} a day"
                    else -> "${state.money(s.remainingMinor)} left"
                }, color = if (s.overspent) c.danger else c.textSecondary)
            }
        }
    }
    val existing = state.budgets.find { it.id == editing }
    if (adding || existing != null) {
        val close = { adding = false; editing = null }
        val used = statuses.map { it.budget.category }.toSet()
        val options = (listOf("__TOTAL__") + state.expenseCategories()).filter { it !in used }
        if (existing == null && options.isEmpty()) {
            AppSheet("All categories have a budget", close) { Body("Tap a budget to change its limit."); PrimaryButton("Close", onClick = close) }
        } else {
            var category by rememberText(existing?.category ?: options.first())
            var limit by rememberText(moneyInput(existing?.limitMinor))
            FormSheet(if (existing == null) "Set budget" else Labels.of(existing.category), close, "Save budget",
                { requireAll(DailyLogic.validAmount(limit) to AmountError) }, { vm.saveBudget(category, limit, month) }) {
                Caption(Labels.month(month))
                AmountField(limit, { limit = it }, state.currency, "Monthly limit")
                if (existing == null) Choices("Applies to", options, category) { category = it }
                if (category == "__TOTAL__") Caption("Counts every expense this month, including categories with their own budget.")
                if (existing != null) DeleteButton("Delete budget", "Your transactions stay as they are.") { vm.deleteBudget(existing.id); close() }
            }
        }
    }
}
