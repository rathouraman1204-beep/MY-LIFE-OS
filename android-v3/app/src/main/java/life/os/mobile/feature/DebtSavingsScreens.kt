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

@Composable
fun EmiScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var paying by rememberSaveable { mutableStateOf<String?>(null) }
    val loans = state.loans.map { it to FinanceMath.analyzeLoan(it) }.sortedBy { it.second.paidOff }
    val active = loans.filter { !it.second.paidOff }

    AddScreen("Add loan", if (loans.isEmpty()) null else ({ adding = true })) {
        if (loans.isEmpty()) item {
            EmptyState(Icons.Outlined.CreditCard, "No loans", "Add a loan to track EMIs, due dates, and when you'll be debt-free.", "Add loan") { adding = true }
        } else item {
            HeroCard {
                HeroHeader("Monthly EMI", state.money(DailyLogic.monthlyEmi(state.loans)))
                val known = active.mapNotNull { it.second.outstandingPrincipalMinor }
                HeroStats(
                    "Active loans" to active.size.toString(),
                    "Outstanding" to if (known.isEmpty() && active.isNotEmpty()) "Not known" else state.approx(known.sum()),
                )
            }
        }
        items(loans, key = { it.first.id }) { (loan, a) ->
            val due = DailyLogic.nextDue(loan, state.loanPayments, state.today)
            val paidThisMonth = state.loanPayments.any { it.loanId == loan.id && it.paymentDate.startsWith(state.month) }
            ChromiumCard(onClick = { open = loan.id }) {
                CardHeader(loan.name, listOfNotNull(loan.lender, "Due on the ${Labels.ordinal(loan.paymentDay)}").joinToString(" · "), Icons.Outlined.CreditCard, c.warning) {
                    Amount(state.money(loan.emiMinor))
                }
                if (loan.totalInstallments != null) {
                    ChromiumProgressIndicator(a.progressPercent / 100f, color = if (a.paidOff) c.success else null)
                    KeyValue("${loan.paidInstallments} of ${loan.totalInstallments} paid", a.estimatedCompletionMonth?.let { "Ends ${Labels.shortMonth(it)}" } ?: "")
                } else Caption("${Labels.count(loan.paidInstallments, "installment")} paid")
                when {
                    a.paidOff -> ChromiumStatusIndicator("Paid off", "ok")
                    paidThisMonth -> ChromiumStatusIndicator("Paid for ${Labels.monthName(state.month)}", "ok")
                    else -> {
                        if (due != null) Caption(if (due < state.today) "Was due ${Labels.shortDate(due)}" else "Due ${Labels.relative(due, state.today)}", color = if (due < state.today) c.danger else c.textSecondary)
                        ChromiumButton("Record payment", { paying = loan.id }, Modifier.fillMaxWidth(), filled = false)
                    }
                }
            }
        }
    }

    loans.find { it.first.id == open }?.let { (loan, a) ->
        val payments = state.loanPayments.filter { it.loanId == loan.id }.sortedByDescending { it.paymentDate }
        var extra by rememberText("2000")
        AppSheet(loan.name, { open = null }) {
            KeyValue("Monthly EMI", state.money(loan.emiMinor))
            loan.linkedAccountId?.let { KeyValue("Paid from", state.accountName(it)) }
            KeyValue("Started", Labels.date(loan.startDate))
            a.remainingInstallments?.let { KeyValue("Installments left", it.toString()) }
            loan.annualInterestRate?.let { KeyValue("Interest rate", "$it% a year") }
            a.outstandingPrincipalMinor?.let { KeyValue("Outstanding principal", state.money(it)) }
            a.totalRemainingPayableMinor?.let { KeyValue("Total left to pay", state.money(it)) }
            if (a.complete && !a.paidOff) KeyValue("Next EMI split", "${state.approx(a.nextPrincipalMinor ?: 0)} principal\n${state.approx(a.nextInterestMinor ?: 0)} interest")
            if (!a.complete) Banner("Add the loan amount, interest rate, and number of installments to see outstanding principal.")
            loan.notes?.let { Body(it) }
            FieldPair(
                { m -> ChromiumButton("Record payment", { open = null; paying = loan.id }, m, enabled = !a.paidOff) },
                { m -> ChromiumButton("Edit", { open = null; editing = loan.id }, m, filled = false) },
            )
            if (payments.isNotEmpty()) {
                FieldLabel("Payment history")
                payments.take(12).forEach { KeyValue("${Labels.date(it.paymentDate)}${it.notes?.let { n -> " · $n" }.orEmpty()}", state.money(it.amountMinor)) }
            }
            if (a.complete && !a.paidOff) {
                Hairline()
                FieldLabel("Pay off faster")
                AmountField(extra, { extra = it }, state.currency, "Extra each month", "This is only an estimate.")
                val sim = FinanceMath.simulateExtraRepayment(loan, Money.parseToMinor(extra))
                KeyValue("Finish sooner by", Labels.count(sim.monthsSaved, "month"), c.success)
                KeyValue("Interest saved", state.approx(sim.interestSavedMinor), c.success)
            }
            val linked = payments.count { p -> state.transactions.any { it.id == p.transactionId } }
            DeleteButton("Delete loan", if (linked == 0) "${loan.name} will be removed."
            else "${loan.name} and ${Labels.count(linked, "linked EMI expense")} will be removed. That money goes back into your account balances.") {
                vm.deleteLoan(loan.id); open = null
            }
        }
    }

    state.loans.find { it.id == paying }?.let { loan ->
        var date by rememberText(state.today)
        var account by rememberText(loan.linkedAccountId?.takeIf { id -> state.accounts.any { it.id == id } } ?: DailyLogic.defaultAccount(state.accounts, state.device.lastAccountId))
        FormSheet("Record EMI payment", { paying = null }, "Confirm payment", {
            requireAll(
                state.accounts.any { it.id == account } to "Choose an account.",
                state.loanPayments.none { it.loanId == loan.id && it.paymentDate == date } to "A payment is already recorded on this date.",
            )
        }, { vm.payEmi(loan, date, account) }) {
            Amount(state.money(loan.emiMinor), large = true)
            Body("Installment ${loan.paidInstallments + 1} of ${loan.name} will be added as an expense" + if (account.isNotEmpty()) " from ${state.accountName(account)}." else ".")
            if (state.loanPayments.any { it.loanId == loan.id && it.paymentDate.take(7) == date.take(7) }) Banner("You already recorded a payment in ${Labels.month(date.take(7))}.", "warn")
            AccountPicker("Paid from", state.accounts, account) { account = it }
            DateField("Payment date", date) { date = it }
        }
    }
    if (adding) LoanSheet(state, vm, null) { adding = false }
    state.loans.find { it.id == editing }?.let { LoanSheet(state, vm, it) { editing = null } }
}

@Composable
private fun LoanSheet(state: LifeOsUiState, vm: LifeOsViewModel, loan: LoanEntity?, onClose: () -> Unit) {
    var name by rememberText(loan?.name.orEmpty())
    var lender by rememberText(loan?.lender.orEmpty())
    var emi by rememberText(moneyInput(loan?.emiMinor))
    var principal by rememberText(moneyInput(loan?.principalMinor))
    var rate by rememberText(loan?.annualInterestRate?.toString().orEmpty())
    var tenure by rememberText(loan?.totalInstallments?.toString().orEmpty())
    var paid by rememberText(loan?.paidInstallments?.toString() ?: "0")
    var start by rememberText(loan?.startDate ?: state.today)
    var day by rememberText(loan?.paymentDay?.toString() ?: state.today.takeLast(2).trimStart('0'))
    var notes by rememberText(loan?.notes.orEmpty())
    var account by rememberText(loan?.linkedAccountId ?: DailyLogic.defaultAccount(state.accounts, state.device.lastAccountId))
    val total = tenure.toIntOrNull()
    val rateValue = rate.toDoubleOrNull()
    val estimate = if (rateValue != null && total != null) FinanceMath.estimateEmi(Money.parseToMinor(principal), rateValue, total) else null

    FormSheet(if (loan == null) "Add loan" else "Edit loan", onClose, "Save loan", {
        requireAll(
            name.isNotBlank() to "Enter a loan name.",
            DailyLogic.validAmount(emi) to "Enter the monthly EMI amount.",
            ((day.toIntOrNull() ?: 0) in 1..31) to "Due day must be between 1 and 31.",
            DailyLogic.validOptionalAmount(principal) to "Enter a valid loan amount.",
            (rate.isBlank() || (rateValue != null && rateValue in 0.0..100.0)) to "Interest rate must be between 0 and 100.",
            (tenure.isBlank() || (total ?: 0) in 1..600) to "Installments must be between 1 and 600.",
            (total == null || (paid.toIntOrNull() ?: 0) <= total) to "Paid installments can't exceed the total.",
        )
    }, {
        val now = LifeOsTime.nowIso()
        val base = loan ?: LoanEntity(newId(), "", null, null, null, 0, null, 0, start, 1, null, null, false, now, now)
        vm.saveLoan(base.copy(
            name = name.trim(), lender = lender.orNull(), emiMinor = Money.parseToMinor(emi),
            principalMinor = Money.parseToMinor(principal).takeIf { it > 0 }, annualInterestRate = rateValue,
            totalInstallments = total, paidInstallments = paid.toIntOrNull() ?: 0, startDate = start,
            paymentDay = day.toInt(), notes = notes.orNull(), linkedAccountId = account.ifBlank { null },
        ))
    }) {
        ChromiumTextField(name, { name = it }, "Loan name")
        ChromiumTextField(lender, { lender = it }, "Lender (optional)")
        AmountField(emi, { emi = it }, state.currency, "Monthly EMI")
        NumberField(day, { day = it }, "Due day of month")
        AccountPicker("Paid from", state.accounts, account) { account = it }
        FieldLabel("Loan details (optional)")
        AmountField(principal, { principal = it }, state.currency, "Loan amount")
        FieldPair(
            { m -> ChromiumTextField(rate, { rate = it }, "Interest %", m, DecimalKeys) },
            { m -> NumberField(tenure, { tenure = it }, "Installments", m) },
        )
        if (estimate != null && estimate != Money.parseToMinor(emi)) LinkButton("Use estimated EMI of ${state.money(estimate)}", { emi = DailyLogic.amountInput(estimate) })
        NumberField(paid, { paid = it }, "Installments already paid")
        DateField("First installment date", start) { start = it }
        NotesField(notes, { notes = it })
    }
}

@Composable
fun SavingsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    var withdraw by rememberSaveable { mutableStateOf(false) }

    AddScreen("New goal", if (state.savings.isEmpty()) null else ({ adding = true })) {
        if (state.savings.isEmpty()) item {
            EmptyState(Icons.Outlined.Savings, "Start saving", "Create a goal like an emergency fund or a trip, and watch it grow.", "Create savings goal") { adding = true }
        } else item {
            HeroCard {
                HeroHeader("Total saved", state.money(state.savings.sumOf { it.currentSavedMinor }))
                HeroStats("Target" to state.money(state.savings.sumOf { it.targetAmountMinor }), "Monthly plan" to state.money(state.savings.sumOf { it.monthlyTargetMinor }))
            }
        }
        items(state.savings, key = { it.id }) { g ->
            val p = FinanceMath.savingsProgress(g)
            ChromiumCard(onClick = { open = g.id }) {
                CardHeader(g.name, "${state.money(g.currentSavedMinor)} of ${state.money(g.targetAmountMinor)}", Icons.Outlined.Savings, c.success) { Amount(Labels.percent(p), color = c.success) }
                ChromiumProgressIndicator((p / 100).toFloat(), color = c.success)
                Caption(savingsOutlook(state, g), color = c.textSecondary)
                FieldPair(
                    { m -> ChromiumButton("Add money", { withdraw = false; moving = g.id }, m, filled = false) },
                    { m -> ChromiumButton("Withdraw", { withdraw = true; moving = g.id }, m, enabled = g.currentSavedMinor > 0, filled = false) },
                )
            }
        }
    }
    state.savings.find { it.id == open }?.let { g ->
        val history = state.contributions.filter { it.goalId == g.id }.sortedWith(compareByDescending<SavingsContributionEntity> { it.date }.thenByDescending { it.createdAt })
        AppSheet(g.name, { open = null }) {
            KeyValue("Saved", state.money(g.currentSavedMinor), c.success)
            KeyValue("Target", state.money(g.targetAmountMinor))
            KeyValue("Still needed", state.money((g.targetAmountMinor - g.currentSavedMinor).coerceAtLeast(0)))
            if (g.monthlyTargetMinor > 0) KeyValue("Monthly plan", state.money(g.monthlyTargetMinor))
            if (g.targetDate.isNotBlank()) KeyValue("Target date", Labels.date(g.targetDate))
            DailyLogic.savingsNeededPerMonth(g, state.today)?.let { KeyValue("Needed each month", state.money(it)) }
            g.linkedAccountId?.let { KeyValue("Kept in", state.accountName(it)) }
            g.notes?.let { Body(it) }
            PrimaryButton("Edit goal") { open = null; editing = g.id }
            if (history.isNotEmpty()) {
                FieldLabel("History")
                history.take(12).forEach { h ->
                    KeyValue(Labels.date(h.date), (if (h.amountMinor < 0) "" else "+") + state.money(h.amountMinor), if (h.amountMinor < 0) c.danger else c.success)
                }
            }
            val linked = history.count { h -> state.transactions.any { it.id == h.transactionId } }
            DeleteButton("Delete savings goal", if (linked == 0) "${g.name} will be removed."
            else "${g.name} and ${Labels.count(linked, "linked transfer")} will be removed. That money goes back to the accounts it came from.") {
                vm.deleteSavings(g.id); open = null
            }
        }
    }
    state.savings.find { it.id == moving }?.let { g -> SavingsMoveSheet(state, vm, g, withdraw) { moving = null } }
    if (adding) SavingsSheet(state, vm, null) { adding = false }
    state.savings.find { it.id == editing }?.let { SavingsSheet(state, vm, it) { editing = null } }
}

private fun savingsOutlook(state: LifeOsUiState, g: SavingsGoalEntity): String {
    if (g.currentSavedMinor >= g.targetAmountMinor) return "Goal reached"
    val finish = DailyLogic.savingsFinish(g, state.today)
    val needed = DailyLogic.savingsNeededPerMonth(g, state.today)
    return when {
        finish != null && needed != null && finish > g.targetDate.take(7) ->
            "On track for ${Labels.shortMonth(finish)}. Save ${state.approx(needed)} a month to finish by ${Labels.shortMonth(g.targetDate.take(7))}."
        finish != null -> "On track to finish by ${Labels.shortMonth(finish)}"
        needed != null -> "Save ${state.approx(needed)} a month to finish by ${Labels.date(g.targetDate)}"
        else -> "${state.money(g.targetAmountMinor - g.currentSavedMinor)} to go"
    }
}

/** Mirrors the account the repository uses to hold savings. */
private fun holdingAccount(state: LifeOsUiState, g: SavingsGoalEntity) =
    state.accounts.find { it.id == g.linkedAccountId } ?: state.accounts.find { it.type == "savings" }

@Composable
private fun SavingsMoveSheet(state: LifeOsUiState, vm: LifeOsViewModel, g: SavingsGoalEntity, withdraw: Boolean, onClose: () -> Unit) {
    val holding = holdingAccount(state, g)
    val options = state.accounts.filter { it.id != holding?.id }
    var amount by rememberText(if (withdraw) "" else moneyInput(g.monthlyTargetMinor))
    var account by rememberText(DailyLogic.defaultAccount(options, state.device.lastAccountId))
    var date by rememberText(state.today)
    if (options.isEmpty()) {
        var adding by remember { mutableStateOf(false) }
        if (adding) AccountSheet(state, vm, null) { adding = false }
        else AppSheet(g.name, onClose) {
            EmptyState(Icons.Outlined.AccountBalanceWallet, "Add another account", "Savings move between this goal's account and another one of yours.", "Add account") { adding = true }
        }
        return
    }
    val place = holding?.name ?: "a new Savings account"
    FormSheet(if (withdraw) "Withdraw from ${g.name}" else "Add to ${g.name}", { onClose() }, if (withdraw) "Withdraw" else "Add money", {
        requireAll(
            DailyLogic.validAmount(amount) to AmountError,
            (!withdraw || Money.parseToMinor(amount) <= g.currentSavedMinor) to "You can withdraw up to ${state.money(g.currentSavedMinor)}.",
            options.any { it.id == account } to "Choose an account.",
        )
    }, { vm.moveSavings(g.id, Money.parseToMinor(amount), date, account, withdraw) }) {
        AmountField(amount, { amount = it }, state.currency, supporting = if (withdraw) "${state.money(g.currentSavedMinor)} available" else null)
        AccountPicker(if (withdraw) "Move to" else "Move from", options, account) { account = it }
        DateField("Date", date) { date = it }
        Caption(if (withdraw) "Money moves out of $place as a transfer." else "Money moves into $place as a transfer, so it doesn't count as spending.")
    }
}

@Composable
private fun SavingsSheet(state: LifeOsUiState, vm: LifeOsViewModel, g: SavingsGoalEntity?, onClose: () -> Unit) {
    var name by rememberText(g?.name.orEmpty())
    var target by rememberText(moneyInput(g?.targetAmountMinor))
    var monthly by rememberText(moneyInput(g?.monthlyTargetMinor))
    var saved by rememberText("")
    var date by rememberText(g?.targetDate.orEmpty())
    var notes by rememberText(g?.notes.orEmpty())
    FormSheet(if (g == null) "New savings goal" else "Edit savings goal", onClose, "Save goal", {
        requireAll(
            name.isNotBlank() to "Enter a goal name.",
            DailyLogic.validAmount(target) to "Enter a target amount.",
            (DailyLogic.validOptionalAmount(monthly) && DailyLogic.validOptionalAmount(saved)) to "Check the optional amounts.",
        )
    }, {
        val now = LifeOsTime.nowIso()
        val base = g ?: SavingsGoalEntity(newId(), "", "General", 0, Money.parseToMinor(saved), 0, "", null, null, false, now, now)
        vm.saveSavings(base.copy(name = name.trim(), targetAmountMinor = Money.parseToMinor(target), monthlyTargetMinor = Money.parseToMinor(monthly), targetDate = date, notes = notes.orNull()))
    }) {
        ChromiumTextField(name, { name = it }, "Goal name")
        AmountField(target, { target = it }, state.currency, "Target")
        AmountField(monthly, { monthly = it }, state.currency, "Monthly plan, optional")
        if (g == null) AmountField(saved, { saved = it }, state.currency, "Already saved, optional", "Counts toward the goal without moving money.")
        DateField("Target date (optional)", date, optional = true) { date = it }
        NotesField(notes, { notes = it })
    }
}
