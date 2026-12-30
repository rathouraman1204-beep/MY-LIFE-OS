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

private data class PeriodStats(
    val tasksDone: Int, val tasks: Int, val habits: Int, val focus: Int, val spent: Long, val income: Long,
    val saved: Long, val emis: Int, val worked: Double, val entries: Int,
) {
    val empty get() = tasks == 0 && habits == 0 && focus == 0 && spent == 0L && income == 0L && saved == 0L && worked == 0.0 && entries == 0
}

private fun LifeOsUiState.period(from: String, to: String): PeriodStats {
    val r = from..to
    val t = tasks.filter { it.date in r }
    val flow = FinanceMath.monthlyCashFlow(transactions.filter { it.date in r }, "")
    return PeriodStats(
        t.count { it.status == "done" }, t.size,
        habitLogs.count { it.date in r && it.status == "completed" },
        studyMinutes(from, to), flow.expenseMinor, flow.incomeMinor,
        contributions.filter { it.date in r }.sumOf { it.amountMinor },
        loanPayments.count { it.paymentDate in r },
        workDays.filter { it.id in r && it.status == "worked" }.sumOf { it.units },
        journal.count { it.date in r },
    )
}

private fun bounds(anchor: String, weekly: Boolean): Pair<String, String> =
    if (weekly) PlannerMath.weekBounds(anchor) else YearMonth.parse(anchor.take(7)).let { it.atDay(1).toString() to it.atEndOfMonth().toString() }

@Composable
fun ReviewScreen(state: LifeOsUiState, weekly: Boolean) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    var anchor by rememberText(state.today)
    val (from, to) = bounds(anchor, weekly)
    val (pFrom, pTo) = bounds(PlannerMath.addDays(from, -1), weekly)
    val now = state.period(from, to)
    val before = state.period(pFrom, pTo)
    val unit = if (weekly) "week" else "month"

    @Composable
    fun Metric(title: String, value: String, diff: Long, show: (Long) -> String, icon: ImageVector, route: String, lowerIsBetter: Boolean = false) {
        val change = when {
            diff == 0L -> "Same as the $unit before"
            diff > 0 -> "${show(diff)} more than the $unit before"
            else -> "${show(-diff)} less than the $unit before"
        }
        val good = if (lowerIsBetter) diff < 0 else diff > 0
        ListRow(title, change, icon, if (diff == 0L) c.textMuted else if (good) c.success else c.warning, { actions.go(route) }) { Amount(value) }
    }
    val n: (Long) -> String = { it.toString() }
    val m: (Long) -> String = { state.money(it) }

    ScreenList(24.dp) {
        item {
            if (weekly) PeriodSwitcher("${Labels.shortDate(from)} – ${Labels.shortDate(to)}", { anchor = pFrom }, { anchor = PlannerMath.addDays(to, 1) }, { anchor = state.today })
            else MonthSwitcher(from.take(7), state.month) { anchor = "$it-01" }
        }
        if (now.empty) {
            item { EmptyState(Icons.Outlined.Assessment, "Nothing recorded this $unit", "Tasks, spending, habits, and focus you track will be summarized here.", "Go to Today") { actions.go(RootTab.Today.route) } }
            return@ScreenList
        }
        item {
            HeroCard {
                HeroHeader("Tasks completed", "${now.tasksDone} of ${now.tasks}")
                HeroStats("Focus" to Labels.duration(now.focus), "Habit check-ins" to now.habits.toString(), "Net" to state.money(now.income - now.spent))
            }
        }
        item {
            Section("Progress") {
                ListCard {
                    Metric("Tasks done", now.tasksDone.toString(), (now.tasksDone - before.tasksDone).toLong(), n, Icons.Outlined.CheckCircle, Routes.Planner)
                    Hairline()
                    Metric("Habit check-ins", now.habits.toString(), (now.habits - before.habits).toLong(), n, Icons.Outlined.LocalFireDepartment, Routes.Habits)
                    Hairline()
                    Metric("Focus time", Labels.duration(now.focus), (now.focus - before.focus).toLong(), { Labels.duration(it.toInt()) }, Icons.Outlined.Timer, Routes.Focus)
                    Hairline()
                    Metric("Journal entries", now.entries.toString(), (now.entries - before.entries).toLong(), n, Icons.Outlined.EditNote, Routes.Journal)
                    if (now.worked > 0 || before.worked > 0) {
                        Hairline()
                        ListRow("Days worked", "Attendance this $unit", Icons.Outlined.WorkOutline, c.info, { actions.go(Routes.Work) }) {
                            Amount(if (now.worked % 1 == 0.0) now.worked.toInt().toString() else now.worked.toString())
                        }
                    }
                }
            }
        }
        item {
            Section("Money") {
                ListCard {
                    Metric("Spent", m(now.spent), now.spent - before.spent, m, Icons.Outlined.Payments, Routes.Analytics, lowerIsBetter = true)
                    Hairline()
                    Metric("Income", m(now.income), now.income - before.income, m, Icons.Outlined.SouthWest, Routes.Transactions)
                    Hairline()
                    Metric("Saved", m(now.saved), now.saved - before.saved, m, Icons.Outlined.Savings, Routes.Savings)
                    if (now.emis > 0) { Hairline(); ListRow("EMIs paid", null, Icons.Outlined.CreditCard, c.info, { actions.go(Routes.Emi) }) { Amount(now.emis.toString()) } }
                }
            }
        }
        val top = FinanceMath.categoryTotals(state.transactions.filter { it.date in from..to }, "").take(3)
        if (top.isNotEmpty()) item {
            Section("Top spending") { ChromiumCard { top.forEach { (cat, v) -> KeyValue(cat, m(v)) } } }
        }
    }
}

private data class Insight(val title: String, val detail: String, val icon: ImageVector, val tone: String, val route: String)

private fun insights(s: LifeOsUiState): List<Insight> = buildList {
    FinanceMath.budgetStatuses(s.budgets, s.transactions, s.month, s.today).forEach { b ->
        val name = Labels.of(b.budget.category)
        if (b.overspent) add(Insight("$name is over budget", "${s.money(-b.remainingMinor)} above your ${s.money(b.budget.limitMinor)} limit", Icons.Outlined.PieChart, "bad", Routes.Budgets))
        else if (b.utilizationPercent >= 80) add(Insight("$name budget is nearly used", "${s.money(b.remainingMinor)} left this month", Icons.Outlined.PieChart, "warn", Routes.Budgets))
    }
    s.loans.forEach { l ->
        val due = DailyLogic.nextDue(l, s.loanPayments, s.today)
        if (due != null && due <= PlannerMath.addDays(s.today, 5)) add(Insight("${l.name} EMI ${if (due < s.today) "not recorded" else "due soon"}", "${s.money(l.emiMinor)} · ${Labels.relative(due, s.today)}", Icons.Outlined.CreditCard, if (due < s.today) "bad" else "warn", Routes.Emi))
    }
    val overdue = s.tasks.count { it.status != "done" && it.date < s.today && it.date >= PlannerMath.addDays(s.today, -30) }
    if (overdue > 0) add(Insight("${Labels.count(overdue, "overdue task")}", "Move them to today or clear them out", Icons.Outlined.CheckCircle, "warn", Routes.Planner))
    val flow = FinanceMath.monthlyCashFlow(s.transactions, s.month)
    if (flow.incomeMinor > 0 && flow.surplusMinor < 0) add(Insight("Spending is ahead of income", "${s.money(-flow.surplusMinor)} more spent than earned this month", Icons.Outlined.TrendingDown, "bad", Routes.Analytics))
    if (flow.incomeMinor > 0 && flow.savingsRatePercent >= 20) add(Insight("You've kept ${Labels.percent(flow.savingsRatePercent)} of your income", "${s.money(flow.surplusMinor)} left over this month", Icons.Outlined.TrendingUp, "ok", Routes.Analytics))
    FinanceMath.categoryTotals(s.transactions, s.month).firstOrNull()?.let { (cat, v) ->
        add(Insight("$cat is your biggest expense", "${s.money(v)} · ${Labels.percent(v * 100.0 / flow.expenseMinor)} of this month", categoryIcon(cat), "info", Routes.Analytics))
    }
    s.savings.forEach { g ->
        val finish = DailyLogic.savingsFinish(g, s.today)
        val need = DailyLogic.savingsNeededPerMonth(g, s.today)
        if (finish != null && need != null && finish > g.targetDate.take(7)) add(Insight("${g.name} is behind schedule", "Save ${s.money(need)} a month to catch up", Icons.Outlined.Savings, "warn", Routes.Savings))
    }
    s.goals.filter { it.status == "active" && it.targetDate != null && it.targetDate <= PlannerMath.addDays(s.today, 14) }.forEach { g ->
        add(Insight("Goal: ${g.title}", "${g.progressPercent}% done · due ${Labels.relative(g.targetDate!!, s.today)}", Icons.Outlined.Flag, "warn", Routes.Goals))
    }
    s.projects.filter { it.stage != "completed" && it.deadline != null && it.deadline <= PlannerMath.addDays(s.today, 14) }.forEach { p ->
        add(Insight("Project: ${p.title}", "Deadline ${Labels.relative(p.deadline!!, s.today)}", Icons.Outlined.RocketLaunch, "warn", Routes.Projects))
    }
    val target = s.prefs?.dailyStudyTargetMinutes ?: 0
    if (target > 0 && s.studySessions.isNotEmpty()) {
        val week = s.studyMinutes(PlannerMath.addDays(s.today, -6), s.today)
        add(Insight("Averaging ${Labels.duration(week / 7)} of focus a day", "Your daily target is ${Labels.duration(target)}", Icons.Outlined.Timer, if (week / 7 >= target) "ok" else "info", Routes.Focus))
    }
    s.habits.forEach { h ->
        val st = s.habitStats(h)
        add(Insight(h.name, "${st.currentStreak}-day streak · ${st.weeklyCompleted} of ${st.weeklyTarget} in the last 7 days", Icons.Outlined.LocalFireDepartment, if (st.weeklyCompleted >= st.weeklyTarget) "ok" else "accent", Routes.Habits))
    }
}

@Composable
fun InsightsScreen(state: LifeOsUiState) {
    val actions = LocalActions.current
    val all = remember(state) { insights(state) }
    val (attention, other) = all.partition { it.tone == "bad" || it.tone == "warn" }
    ScreenList(24.dp) {
        if (all.isEmpty()) item {
            EmptyState(Icons.Outlined.Lightbulb, "No insights yet", "As you track money, tasks, and habits, patterns and reminders will show up here.", "Go to Today") { actions.go(RootTab.Today.route) }
        }
        listOf("Needs attention" to attention, "How you're doing" to other).filter { it.second.isNotEmpty() }.forEach { (title, list) ->
            item { Section(title) { Rows(list) { i -> ListRow(i.title, i.detail, i.icon, toneColor(i.tone), { actions.go(i.route) }, chevron = true) } } }
        }
    }
}
