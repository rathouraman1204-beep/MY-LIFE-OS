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
import kotlin.math.roundToInt

@Composable
fun AnalyticsScreen(state: LifeOsUiState) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    var month by rememberText(state.month)
    var trend by rememberText("expense")
    val flow = FinanceMath.monthlyCashFlow(state.transactions, month)
    val prev = FinanceMath.monthlyCashFlow(state.transactions, YearMonth.parse(month).minusMonths(1).toString())
    val totals = FinanceMath.categoryTotals(state.transactions, month)

    if (state.transactions.none { it.type != "transfer" }) {
        ScreenList { item { EmptyState(Icons.Outlined.BarChart, "Nothing to analyze yet", "Add a few expenses to see where your money goes.", "Add expense") { actions.add(QuickAdd.Expense) } } }
        return
    }
    ScreenList(24.dp) {
        item { MonthSwitcher(month, state.month) { month = it } }
        item {
            HeroCard {
                HeroHeader("Spent in ${Labels.month(month)}", state.money(flow.expenseMinor))
                if (prev.expenseMinor > 0) {
                    val change = ((flow.expenseMinor - prev.expenseMinor) * 100.0 / prev.expenseMinor).roundToInt()
                    Text(when {
                        change > 0 -> "$change% more than the month before"
                        change < 0 -> "${-change}% less than the month before"
                        else -> "Same as the month before"
                    }, color = c.onHeroMuted, style = MaterialTheme.typography.bodySmall)
                }
                HeroStats(
                    "Income" to state.money(flow.incomeMinor),
                    "Net" to state.money(flow.surplusMinor),
                    "Saved" to if (flow.incomeMinor > 0) Labels.percent(flow.savingsRatePercent) else "–",
                )
            }
        }
        item {
            ChromiumCard {
                Title("Last 6 months")
                Segmented(listOf("expense", "income"), trend, { if (it == "expense") "Spending" else "Income" }) { trend = it }
                ChromiumBarChart(DailyLogic.lastMonths(month, 6).map { m ->
                    val f = FinanceMath.monthlyCashFlow(state.transactions, m)
                    Labels.monthName(m) to if (trend == "expense") f.expenseMinor else f.incomeMinor
                }) { state.money(it) }
            }
        }
        if (totals.isEmpty()) item { EmptyState(Icons.Outlined.BarChart, "No spending this month", "Expenses you add will be grouped by category here.") }
        else {
            item {
                Section("By category") {
                    ChromiumCard(spacing = 14.dp) {
                        totals.forEach { (cat, sum) ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(categoryIcon(cat), null, tint = c.accent, modifier = Modifier.size(20.dp))
                                    Box(Modifier.weight(1f)) { KeyValue(cat, "${state.money(sum)} · ${Labels.percent(sum * 100.0 / flow.expenseMinor)}") }
                                }
                                ChromiumProgressIndicator(sum.toFloat() / totals.first().second)
                            }
                        }
                    }
                }
            }
            item {
                Section("Needs and wants") {
                    ChromiumCard {
                        KeyValue("Needs (essential)", state.money(flow.essentialMinor))
                        KeyValue("Wants (discretionary)", state.money(flow.discretionaryMinor))
                        ChromiumProgressIndicator(flow.essentialMinor.toFloat() / flow.expenseMinor, color = c.info)
                        Caption("${Labels.percent(flow.essentialMinor * 100.0 / flow.expenseMinor)} went to needs.")
                        val emi = DailyLogic.monthlyEmi(state.loans)
                        if (emi > 0) {
                            Hairline()
                            KeyValue("Monthly EMI commitment", state.money(emi))
                            if (flow.incomeMinor > 0) Caption("EMIs equal ${Labels.percent(emi * 100.0 / flow.incomeMinor)} of this month's income.")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SimulatorScreen(state: LifeOsUiState) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    // EMI payments are already in the ledger, so leave them out of spending to avoid counting them twice.
    val ledger = state.transactions.filter { !(it.type == "expense" && it.category == "EMI & Debt") }
    val prevMonth = YearMonth.parse(state.month).minusMonths(1).toString()
    var basis by rememberText(if (FinanceMath.monthlyCashFlow(ledger, state.month).incomeMinor == 0L && FinanceMath.monthlyCashFlow(ledger, prevMonth).incomeMinor > 0) prevMonth else state.month)
    val flow = FinanceMath.monthlyCashFlow(ledger, basis)
    val income = flow.incomeMinor + flow.expectedIncomeMinor
    val emi = DailyLogic.monthlyEmi(state.loans)
    val start = FinanceMath.accountBalances(state.accounts.filter { it.type != "credit" }, state.transactions).sumOf { it.balanceMinor.coerceAtLeast(0) }

    if (state.transactions.isEmpty() && state.loans.isEmpty()) {
        ScreenList { item { EmptyState(Icons.Outlined.Tune, "Add some income first", "The planner uses your real income and spending to project your balance.", "Add income") { actions.add(QuickAdd.Income) } } }
        return
    }
    var incomePct by rememberSaveable { mutableIntStateOf(0) }
    var needsPct by rememberSaveable { mutableIntStateOf(0) }
    var wantsPct by rememberSaveable { mutableIntStateOf(0) }
    var extra by rememberSaveable { mutableLongStateOf(0L) }
    var months by rememberSaveable { mutableIntStateOf(12) }
    val (base, sim) = FinanceMath.whatIfSurplus(income, flow.essentialMinor, flow.discretionaryMinor, emi, income * incomePct / 100, needsPct, wantsPct, extra)
    fun pct(v: Int) = if (v > 0) "+$v%" else "$v%"

    ScreenList(24.dp) {
        item {
            HeroCard {
                HeroHeader("Balance in $months months", state.approx(start + sim * months))
                HeroStats("Left each month" to state.approx(sim), "Without changes" to state.approx(start + base * months))
            }
        }
        item { Segmented(listOf(6, 12, 24, 36), months, { "${it}m" }) { months = it } }
        item {
            Section("Adjust", "Reset", { incomePct = 0; needsPct = 0; wantsPct = 0; extra = 0 }) {
                ChromiumCard {
                    SliderField("Income", "${pct(incomePct)} · ${state.approx(income + income * incomePct / 100)}", incomePct.toFloat(), -50f..100f) { incomePct = (it / 5).roundToInt() * 5 }
                    SliderField("Needs", "${pct(needsPct)} · ${state.approx(flow.essentialMinor * (100 + needsPct) / 100)}", needsPct.toFloat(), -50f..50f) { needsPct = (it / 5).roundToInt() * 5 }
                    SliderField("Wants", "${pct(wantsPct)} · ${state.approx(flow.discretionaryMinor * (100 + wantsPct) / 100)}", wantsPct.toFloat(), -100f..100f) { wantsPct = (it / 5).roundToInt() * 5 }
                    if (emi > 0) {
                        val step = 500_00L
                        val steps = ((emi / step).toInt()).coerceIn(4, 40)
                        SliderField("Extra EMI payment", state.money(extra), (extra / step).toFloat(), 0f..steps.toFloat(), 0) { extra = it.roundToInt() * step }
                    }
                }
            }
        }
        item {
            Section("Projection") {
                ChromiumCard {
                    val every = (months / 6).coerceAtLeast(1)
                    ChromiumBarChart((every..months step every).map { n -> "${n}m" to start + sim * n }) { state.approx(it) }
                    if (sim < 0) Caption("At this rate you spend ${state.approx(-sim)} more than you earn each month.", color = c.danger)
                }
            }
        }
        if (extra > 0) item {
            Section("Faster loan payoff") {
                ChromiumCard {
                    state.loans.filter { !FinanceMath.analyzeLoan(it).paidOff }.forEach { loan ->
                        val r = FinanceMath.simulateExtraRepayment(loan, extra)
                        Title(loan.name)
                        if (r.canSimulate) Body("Done ${Labels.count(r.monthsSaved, "month")} sooner, saving ${state.approx(r.interestSavedMinor)} in interest.", color = c.success)
                        else Body("Add the loan amount, rate, and installments to estimate this.")
                    }
                    if (state.loans.size > 1) Caption("Each estimate assumes the full extra payment goes to that loan.")
                }
            }
        }
        item {
            Section("Based on") {
                ChromiumCard {
                    Segmented(listOf(prevMonth, state.month), basis, { Labels.shortMonth(it) }) { basis = it }
                    KeyValue("Income (including expected)", state.money(income))
                    KeyValue("Spending", state.money(flow.expenseMinor))
                    KeyValue("EMIs", state.money(emi))
                    KeyValue("Starting balance", state.money(start))
                    Caption("Nothing here changes your records.")
                }
            }
        }
    }
}
