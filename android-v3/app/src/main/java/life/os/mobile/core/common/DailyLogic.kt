package life.os.mobile.core.common

import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.LoanPaymentEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.StudySessionEntity
import life.os.mobile.core.database.TransactionEntity
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class ExpensePreset(val label: String, val category: String, val essentiality: String)

data class BudgetSummary(val limitMinor: Long, val spentMinor: Long, val overall: Boolean) {
    val remainingMinor get() = limitMinor - spentMinor
    val fraction get() = if (limitMinor <= 0) 0f else spentMinor.toFloat() / limitMinor
}

data class Milestone(val id: String, val title: String, val done: Boolean)

object DailyLogic {
    /** V2's quick-expense presets, followed by common everyday categories. */
    val presets = listOf(
        ExpensePreset("Food", "Dining & Coffee", "discretionary"),
        ExpensePreset("Petrol", "Transport", "essential"),
        ExpensePreset("Groceries", "Groceries", "essential"),
        ExpensePreset("Bills", "Utilities & Internet", "essential"),
        ExpensePreset("Health", "Health & Fitness", "essential"),
        ExpensePreset("Fun", "Personal & Leisure", "discretionary"),
        ExpensePreset("Other", "General", "essential"),
    )

    private val essentialCategories = setOf(
        "Housing & Rent", "Groceries", "Utilities & Internet", "Transport", "Education & Books", "Health & Fitness", "EMI & Debt",
    )

    fun defaultEssentiality(category: String) = if (category in essentialCategories) "essential" else "discretionary"

    fun spentOn(transactions: List<TransactionEntity>, date: String): Long =
        transactions.filter { it.type == "expense" && it.date == date }.sumOf { it.amountMinor }

    fun totalBalance(accounts: List<AccountEntity>, transactions: List<TransactionEntity>): Long =
        FinanceMath.accountBalances(accounts, transactions).sumOf { it.balanceMinor }

    /** The overall cap already includes category limits, so the two are never added together. */
    fun budgetSummary(statuses: List<BudgetStatus>): BudgetSummary? {
        if (statuses.isEmpty()) return null
        statuses.find { it.budget.category == "__TOTAL__" }?.let { return BudgetSummary(it.budget.limitMinor, it.spentMinor, true) }
        return BudgetSummary(statuses.sumOf { it.budget.limitMinor }, statuses.sumOf { it.spentMinor }, false)
    }

    fun defaultAccount(accounts: List<AccountEntity>, remembered: String?): String =
        (accounts.find { it.id == remembered } ?: accounts.find { it.type == "bank" } ?: accounts.firstOrNull())?.id.orEmpty()

    fun monthlyEmi(loans: List<LoanEntity>): Long = loans.filter { !FinanceMath.analyzeLoan(it).paidOff }.sumOf { it.emiMinor }

    /** Next due date for a loan, skipping this month once a payment is recorded in it. */
    fun nextDue(loan: LoanEntity, payments: List<LoanPaymentEntity>, today: String): String? {
        if (FinanceMath.analyzeLoan(loan).paidOff) return null
        val month = YearMonth.parse(today.take(7))
        val paid = payments.any { it.loanId == loan.id && it.paymentDate.startsWith(month.toString()) }
        return CalendarEvents.salaryDate(if (paid) month.plusMonths(1) else month, loan.paymentDay).toString()
    }

    fun savingsFinish(goal: SavingsGoalEntity, today: String): String? {
        val left = goal.targetAmountMinor - goal.currentSavedMinor
        if (left <= 0 || goal.monthlyTargetMinor <= 0) return null
        val months = (left + goal.monthlyTargetMinor - 1) / goal.monthlyTargetMinor
        return YearMonth.parse(today.take(7)).plusMonths(months.coerceAtMost(1200)).toString()
    }

    fun savingsNeededPerMonth(goal: SavingsGoalEntity, today: String): Long? {
        val left = goal.targetAmountMinor - goal.currentSavedMinor
        val target = runCatching { LocalDate.parse(goal.targetDate) }.getOrNull() ?: return null
        val now = LocalDate.parse(today)
        if (left <= 0 || target.isBefore(now)) return null
        val months = ChronoUnit.MONTHS.between(YearMonth.from(now), YearMonth.from(target)).coerceAtLeast(1)
        return (left + months - 1) / months
    }

    fun lastMonths(month: String, count: Int): List<String> =
        (count - 1 downTo 0).map { YearMonth.parse(month).minusMonths(it.toLong()).toString() }

    fun timerElapsed(timer: ActiveTimerEntity?, now: Long): Long {
        if (timer == null) return 0
        val running = if (timer.status == "running" && timer.startedAtMs != null) (now - timer.startedAtMs).coerceAtLeast(0) else 0L
        return timer.pausedAccumulatedMs + running
    }

    /** Manual sessions store a plain date; timed sessions store a UTC instant that must be read in local time. */
    fun sessionDate(session: StudySessionEntity, timezone: String): String {
        if (session.mode == "manual") return session.startedAt.take(10)
        return runCatching { Instant.parse(session.startedAt).atZone(LifeOsTime.zone(timezone)).toLocalDate().toString() }
            .getOrDefault(session.startedAt.take(10))
    }

    fun isInternalNote(note: String?) = note != null && Regex("^(loan|savings|savings-withdraw):").containsMatchIn(note)

    fun amountInput(minor: Long): String =
        if (minor % 100 == 0L) (minor / 100).toString() else BigDecimal.valueOf(minor, 2).toPlainString()

    fun validAmount(input: String): Boolean {
        val cleaned = input.replace(Regex("[,\\s₹$€£¥]"), "")
        return Regex("^\\d{1,11}(\\.\\d{0,2})?$|^\\.\\d{1,2}$").matches(cleaned) && Money.parseToMinor(cleaned) > 0
    }

    /** Blank, zero, or a positive amount. */
    fun validOptionalAmount(input: String): Boolean =
        input.isBlank() || validAmount(input) || Regex("^0+(\\.0{0,2})?$").matches(input.trim())

    fun validSignedAmount(input: String): Boolean = validOptionalAmount(input.trim().removePrefix("-"))

    fun currencySymbol(currency: String) = when (currency.uppercase()) {
        "INR" -> "₹"; "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; "JPY" -> "¥"; else -> currency.uppercase()
    }
}

object JsonLists {
    fun strings(raw: String?): List<String> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun encode(values: List<String>): String = JSONArray(values).toString()

    fun split(text: String, separator: Char = ','): List<String> = text.split(separator).map { it.trim() }.filter { it.isNotEmpty() }

    fun milestones(raw: String?): List<Milestone> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { Milestone(it.optString("id", "m$i"), it.optString("title"), it.optBoolean("done")) }
        }
    }.getOrDefault(emptyList())

    fun encodeMilestones(items: List<Milestone>): String =
        JSONArray(items.map { JSONObject().put("id", it.id).put("title", it.title).put("done", it.done) }).toString()

    fun progress(items: List<Milestone>, fallback: Int): Int =
        if (items.isEmpty()) fallback else Math.round(items.count { it.done } * 100f / items.size)
}
