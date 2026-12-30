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

private val WorkStatuses = listOf("worked", "half", "paid_leave", "unpaid_leave", "day_off")

private fun statusKey(day: WorkDayEntity?) = when {
    day == null -> null
    day.status == "worked" && day.units == 0.5 -> "half"
    else -> day.status
}

private fun days(n: Double) = if (n % 1.0 == 0.0) n.toInt().toString() else n.toString()

@Composable
private fun workColor(day: WorkDayEntity): Color {
    val c = LocalChromium.current
    return when (day.status) {
        "worked" -> if (day.units < 1) c.info else c.success
        "paid_leave" -> c.warning
        "unpaid_leave", "leave" -> c.danger
        else -> c.textMuted
    }
}

private fun perUnit(basis: String) = when (basis) { "hourly" -> "hour"; "daily" -> "day"; else -> "month" }

@Composable
fun WorkScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val rule = state.payRule()
    var month by rememberText(state.month)
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var setup by rememberSaveable { mutableStateOf(false) }
    var salaryOpen by rememberSaveable { mutableStateOf(false) }
    var txOpen by rememberSaveable { mutableStateOf<String?>(null) }
    val byDate = state.workDays.associateBy { it.id }
    val monthDays = state.workDays.filter { it.id.startsWith(month) }
    val estimate = WorkPay.monthEstimate(monthDays, rule)
    val expected = if (rule?.basis == "monthly") rule.rateMinor else estimate
    val salary = SalaryLedger.managedRowForMonth(state.transactions, month)
    val history = state.transactions.filter { it.type == "income" && it.incomeSource == "salary" }
    val received = history.filter { it.date.startsWith(month) && it.incomeStatus != "expected" }.sumOf { it.amountMinor }
    val today = byDate[state.today]
    fun sum(status: String) = monthDays.filter { it.status == status }.sumOf { it.units }

    ScreenList(24.dp) {
        item {
            ChromiumCard {
                CardHeader("Today · ${workLabel(today)}", today?.let { Labels.timeRange(it.startTime, it.endTime) } ?: Labels.dayDate(state.today),
                    Icons.Outlined.WorkOutline, today?.let { workColor(it) } ?: c.warning) {
                    IconAction(Icons.Outlined.Edit, "Edit today's details", { editing = state.today })
                }
                Choices(null, WorkStatuses, statusKey(today)) { s ->
                    // Hourly pay needs shift times, so open the details form.
                    if (rule?.basis == "hourly" && (s == "worked" || s == "half") && today?.startTime == null) editing = state.today else vm.markWork(s)
                }
            }
        }
        item { MonthSwitcher(month, state.month) { month = it } }
        item {
            if (rule == null && salary == null) ChromiumCard {
                CardHeader("Set up your pay", "Add your salary to estimate earnings and track payday.", Icons.Outlined.Payments)
                PrimaryButton("Set up pay") { setup = true }
                LinkButton("Record salary without setup", { salaryOpen = true })
            } else HeroCard {
                val isPaid = salary != null && salary.incomeStatus != "expected"
                HeroHeader(if (isPaid) "Salary received" else "Expected salary", state.money(if (isPaid) received else salary?.amountMinor ?: expected))
                val payday = salary?.date ?: rule?.let { SalaryLedger.paymentDate("$month-01", it.paymentDay) }
                HeroStats("Payday" to (payday?.let { Labels.shortDate(it) } ?: "–"), "Earned so far" to state.approx(estimate))
                HeroButton(if (isPaid) "Edit salary" else "Record salary", Icons.Outlined.Payments, Modifier.fillMaxWidth(), primary = !isPaid) { salaryOpen = true }
            }
        }
        item {
            Section("Attendance") {
                ChromiumCard(padding = 12.dp) {
                    MonthGrid(month) { date, d ->
                        val day = byDate[date]
                        val tint = day?.let { workColor(it) }
                        Box(
                            Modifier.fillMaxWidth().height(44.dp).padding(2.dp).clip(RoundedCornerShape(10.dp))
                                .background(tint?.let { c.soft(it) } ?: Color.Transparent)
                                .then(if (date == state.today) Modifier.border(1.5.dp, c.accent, RoundedCornerShape(10.dp)) else Modifier)
                                .clickable(role = Role.Button) { editing = date }
                                .clearAndSetSemantics { contentDescription = "${Labels.date(date)}, ${workLabel(day)}" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("$d", color = tint ?: if (date > state.today) c.textMuted else c.textPrimary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Hairline()
                    StatRow("Worked" to days(sum("worked")), "Paid leave" to days(sum("paid_leave")), "Unpaid" to days(sum("unpaid_leave") + sum("leave")), "Off" to days(sum("day_off")))
                    val minutes = monthDays.sumOf { WorkPay.workedMinutes(it) ?: 0 }
                    Caption((if (minutes > 0) "${Labels.duration(minutes)} logged. " else "") + (if (rule != null) "Days off are paid. " else "") + "Tap a day to mark it.")
                }
            }
        }
        if (rule != null) item {
            Section("Pay settings") {
                ListCard {
                    ListRow("${state.money(rule.rateMinor)} per ${perUnit(rule.basis)}", "Paid on the ${Labels.ordinal(rule.paymentDay)} of each month", Icons.Outlined.Payments, onClick = { setup = true }, chevron = true)
                    state.workSettings?.annualPaidLeaveDays?.let { allowance ->
                        val used = state.workDays.filter { it.status == "paid_leave" && it.id.startsWith(month.take(4)) }.sumOf { it.units }
                        Hairline()
                        ListRow("${days((allowance - used).coerceAtLeast(0.0))} paid leave days left", "${days(used)} of ${days(allowance)} used in ${month.take(4)}", Icons.Outlined.BeachAccess, c.warning)
                    }
                }
            }
        }
        if (history.isNotEmpty()) item {
            Section("Salary history") { Rows(history.take(6)) { tx -> TransactionRow(state, tx) { txOpen = tx.id } } }
        }
    }
    editing?.let { WorkDaySheet(state, vm, it, byDate[it]) { editing = null } }
    if (setup) PaySheet(state, vm, rule) { setup = false }
    if (salaryOpen) SalarySheet(state, vm, month, salary, expected) { salaryOpen = false }
    state.transactions.find { it.id == txOpen }?.let { TransactionSheet(state, vm, it) { txOpen = null } }
}

@Composable
private fun WorkDaySheet(state: LifeOsUiState, vm: LifeOsViewModel, date: String, day: WorkDayEntity?, onClose: () -> Unit) {
    val rule = WorkPay.parse(day?.payRuleJson) ?: state.payRule()
    val last = state.workDays.firstOrNull { it.startTime != null && it.endTime != null && it.id <= date }
    val prefill = day == null && rule?.basis == "hourly"
    var status by rememberText(day?.status ?: "worked")
    var units by rememberSaveable { mutableDoubleStateOf(day?.units ?: 1.0) }
    var start by rememberText(day?.startTime ?: if (prefill) last?.startTime ?: "09:00" else "")
    var end by rememberText(day?.endTime ?: if (prefill) last?.endTime ?: "18:00" else "")
    var pause by rememberText((day?.breakMinutes ?: if (prefill) last?.breakMinutes ?: 0 else 0).takeIf { it > 0 }?.toString().orEmpty())
    var notes by rememberText(day?.notes.orEmpty())
    val worked = status == "worked"
    val draft = WorkDayEntity(date, status, units, start.orNull().takeIf { worked }, end.orNull().takeIf { worked }, if (worked) pause.toIntOrNull() ?: 0 else 0, notes.trim(), null, "")
    FormSheet(Labels.dayDate(date), onClose, "Save day", {
        requireAll(
            (!worked || start.isBlank() == end.isBlank()) to "Enter both start and end times, or clear both.",
            (!worked || rule?.basis != "hourly" || start.isNotBlank()) to "Enter your shift times to calculate hourly pay.",
            (!worked || start.isNotBlank() || draft.breakMinutes == 0) to "Add shift times before entering a break.",
            (draft.startTime == null || WorkPay.workedMinutes(draft) != null) to "The break must be shorter than the shift.",
        )
    }, { vm.saveWorkDay(date, status, units, draft.startTime.orEmpty(), draft.endTime.orEmpty(), draft.breakMinutes, draft.notes) }) {
        Choices(null, withCurrent(listOf("worked", "paid_leave", "unpaid_leave", "day_off"), day?.status), status) { status = it }
        Segmented(listOf(1.0, 0.5), units, { if (it == 1.0) "Full day" else "Half day" }) { units = it }
        if (worked) {
            FieldPair({ m -> TimeField("Start", start, m) { start = it } }, { m -> TimeField("End", end, m, "18:00") { end = it } })
            if (start.isBlank() && last != null) LinkButton("Use last shift (${Labels.timeRange(last.startTime, last.endTime)})", {
                start = last.startTime!!; end = last.endTime!!; pause = last.breakMinutes.takeIf { it > 0 }?.toString().orEmpty()
            })
            if (start.isNotBlank()) NumberField(pause, { pause = it }, "Break (minutes)")
        }
        val pay = WorkPay.estimate(draft, rule)
        val mins = WorkPay.workedMinutes(draft)
        if (pay != null || mins != null) KeyValue(mins?.let { "${Labels.duration(it)} worked" } ?: "Estimated pay", pay?.let { state.approx(it) } ?: "")
        NotesField(notes, { notes = it.take(500) })
        if (day != null) DeleteButton("Clear this day", "Attendance for ${Labels.date(date)} will be removed.") { vm.deleteWorkDay(date); onClose() }
    }
}

@Composable
private fun PaySheet(state: LifeOsUiState, vm: LifeOsViewModel, rule: PayRule?, onClose: () -> Unit) {
    var basis by rememberText(rule?.basis ?: "monthly")
    var rate by rememberText(moneyInput(rule?.rateMinor))
    var paidDays by rememberText((rule?.paidDaysInMonth ?: 30).toString())
    var leaveHours by rememberText(days((rule?.paidLeaveMinutes ?: 480) / 60.0))
    var payday by rememberText((rule?.paymentDay ?: 1).toString())
    var allowance by rememberText(state.workSettings?.annualPaidLeaveDays?.let { days(it) }.orEmpty())
    val leaveMinutes = leaveHours.toDoubleOrNull()?.let { Math.round(it * 60).toInt() } ?: 0
    val allowanceValue = allowance.toDoubleOrNull()
    FormSheet("Pay settings", onClose, "Save pay settings", {
        requireAll(
            DailyLogic.validAmount(rate) to AmountError,
            (basis != "monthly" || (paidDays.toIntOrNull() ?: 0) in 1..31) to "Paid days must be between 1 and 31.",
            (basis != "hourly" || leaveMinutes in 1..1440) to "Hours per leave day must be between 1 and 24.",
            ((payday.toIntOrNull() ?: 0) in 1..31) to "Payday must be between 1 and 31.",
            (allowance.isBlank() || (allowanceValue != null && allowanceValue in 0.0..366.0 && (allowanceValue * 2) % 1.0 == 0.0)) to "Enter paid leave in whole or half days.",
        )
    }, {
        vm.savePay(PayRule(basis, Money.parseToMinor(rate), paidDays.toIntOrNull()?.coerceIn(1, 31) ?: 30,
            if (basis == "hourly") leaveMinutes else rule?.paidLeaveMinutes ?: 480, payday.toInt()), allowanceValue)
    }) {
        Segmented(listOf("monthly", "daily", "hourly"), basis) { basis = it }
        AmountField(rate, { rate = it }, state.currency, "Pay per ${perUnit(basis)}")
        if (basis == "monthly") NumberField(paidDays, { paidDays = it }, "Paid days per month", supporting = "Used to estimate what one day is worth.")
        if (basis == "hourly") ChromiumTextField(leaveHours, { leaveHours = it }, "Paid hours per leave day", keyboardOptions = DecimalKeys)
        NumberField(payday, { payday = it }, "Payday (day of month)")
        ChromiumTextField(allowance, { allowance = it }, "Paid leave days per year (optional)", keyboardOptions = DecimalKeys)
        if (rule != null) Caption("Days you've already marked keep the rate they were saved with.")
    }
}

@Composable
private fun SalarySheet(state: LifeOsUiState, vm: LifeOsViewModel, month: String, salary: TransactionEntity?, estimate: Long, onClose: () -> Unit) {
    val expected = salary?.expectedAmountMinor ?: estimate
    var received by rememberSaveable { mutableStateOf(true) }
    var amount by rememberText(moneyInput(salary?.amountMinor ?: estimate))
    var account by rememberText(salary?.accountId?.takeIf { id -> state.accounts.any { it.id == id } } ?: DailyLogic.defaultAccount(state.accounts, null))
    val payday = SalaryLedger.paymentDate("$month-01", state.payRule()?.paymentDay ?: 1)
    FormSheet("Salary for ${Labels.month(month)}", onClose, if (received) "Mark received" else "Save as expected", {
        requireAll(DailyLogic.validAmount(amount) to AmountError, state.accounts.any { it.id == account } to "Choose an account.")
    }, {
        val minor = Money.parseToMinor(amount)
        vm.recordMonthSalary(month, minor, received, if (received && expected > 0) expected else minor, account)
    }) {
        Segmented(listOf(true, false), received, { if (it) "Received" else "Expected" }) { received = it }
        AmountField(amount, { amount = it }, state.currency, supporting = if (received && expected > 0) "Expected: ${state.money(expected)}" else null)
        AccountPicker("Account", state.accounts, account) { account = it }
        Caption(if (received) "Recorded as income on ${Labels.date(payday)} and added to your balance." else "Expected salary stays out of your balance until it's received.")
        if (salary != null) DeleteButton("Remove this salary", "The salary entry for ${Labels.month(month)} will be deleted.") { vm.deleteTransaction(salary.id); onClose() }
    }
}
