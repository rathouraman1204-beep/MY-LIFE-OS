package life.os.mobile.core.common

import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.BudgetEntity
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.TransactionEntity
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class AccountBalance(
    val account: AccountEntity,
    val balanceMinor: Long,
    val inflowsMinor: Long,
    val outflowsMinor: Long,
)

data class MonthlyCashFlow(
    val incomeMinor: Long,
    val expectedIncomeMinor: Long,
    val expenseMinor: Long,
    val surplusMinor: Long,
    val essentialMinor: Long = 0,
    val discretionaryMinor: Long = 0,
    val savingsRatePercent: Double = 0.0,
)

data class BudgetStatus(
    val budget: BudgetEntity,
    val spentMinor: Long,
    val remainingMinor: Long,
    val utilizationPercent: Double,
    val dailyAllowanceMinor: Long,
    val overspent: Boolean,
)

data class LoanAnalysis(
    val remainingInstallments: Int?,
    val outstandingPrincipalMinor: Long?,
    val totalRemainingPayableMinor: Long?,
    val estimatedCompletionMonth: String?,
    val progressPercent: Int,
    val nextInterestMinor: Long?,
    val nextPrincipalMinor: Long?,
    val paidOff: Boolean,
    val complete: Boolean,
    val note: String,
)

data class ExtraRepayment(
    val canSimulate: Boolean,
    val baselineMonths: Int,
    val newMonths: Int,
    val monthsSaved: Int,
    val baselineInterestMinor: Long = 0,
    val newInterestMinor: Long = 0,
    val interestSavedMinor: Long,
    val reasonIfUnavailable: String? = null,
)

object FinanceMath {
    fun accountBalances(accounts: List<AccountEntity>, transactions: List<TransactionEntity>): List<AccountBalance> {
        val inflows = mutableMapOf<String, Long>()
        val outflows = mutableMapOf<String, Long>()
        accounts.forEach {
            inflows[it.id] = 0
            outflows[it.id] = 0
        }
        for (tx in transactions) {
            when (tx.type) {
                "income" -> if (tx.incomeStatus != "expected") {
                    inflows[tx.accountId] = (inflows[tx.accountId] ?: 0) + tx.amountMinor
                }
                "expense" -> outflows[tx.accountId] = (outflows[tx.accountId] ?: 0) + tx.amountMinor
                "transfer" -> {
                    outflows[tx.accountId] = (outflows[tx.accountId] ?: 0) + tx.amountMinor
                    tx.toAccountId?.let { inflows[it] = (inflows[it] ?: 0) + tx.amountMinor }
                }
            }
        }
        return accounts.map { account ->
            val inn = inflows[account.id] ?: 0
            val out = outflows[account.id] ?: 0
            AccountBalance(account, account.openingBalanceMinor + inn - out, inn, out)
        }
    }

    fun monthlyCashFlow(transactions: List<TransactionEntity>, month: String): MonthlyCashFlow {
        var income = 0L
        var expected = 0L
        var expense = 0L
        var essential = 0L
        var discretionary = 0L
        for (tx in transactions) {
            if (!tx.date.startsWith(month)) continue
            when (tx.type) {
                "income" -> if (tx.incomeStatus == "expected") {
                    expected += tx.expectedAmountMinor ?: tx.amountMinor
                } else {
                    income += tx.amountMinor
                }
                "expense" -> {
                    expense += tx.amountMinor
                    if (tx.essentiality == "essential") essential += tx.amountMinor else discretionary += tx.amountMinor
                }
            }
        }
        val rate = if (income > 0) ((income - expense) * 1000.0 / income).roundToInt() / 10.0 else 0.0
        return MonthlyCashFlow(income, expected, expense, income - expense, essential, discretionary, rate)
    }

    fun whatIfSurplus(
        incomeMinor: Long,
        essentialMinor: Long,
        discretionaryMinor: Long,
        emiMinor: Long,
        incomeDeltaMinor: Long,
        essentialDeltaPercent: Int,
        discretionaryDeltaPercent: Int,
        extraEmiMinor: Long,
    ): Pair<Long, Long> {
        val baseline = incomeMinor - (essentialMinor + discretionaryMinor + emiMinor)
        val simIncome = max(0L, incomeMinor + incomeDeltaMinor)
        val simEssential = max(0L, (essentialMinor * (100 + essentialDeltaPercent) / 100.0).roundToLong())
        val simDiscretionary = max(0L, (discretionaryMinor * (100 + discretionaryDeltaPercent) / 100.0).roundToLong())
        val simulated = simIncome - (simEssential + simDiscretionary + emiMinor + max(0L, extraEmiMinor))
        return baseline to simulated
    }

    fun budgetStatuses(
        budgets: List<BudgetEntity>,
        transactions: List<TransactionEntity>,
        month: String,
        today: String,
    ): List<BudgetStatus> {
        val monthBudgets = budgets.filter { it.month == month }
        val expenses = transactions.filter { it.type == "expense" && it.date.startsWith(month) }
        val totalSpent = expenses.sumOf { it.amountMinor }
        val remainingDays = PlannerMath.daysRemainingInMonth(today, month).coerceAtLeast(1)
        return monthBudgets.map { budget ->
            val spent = if (budget.category == "__TOTAL__") totalSpent
            else expenses.filter { it.category == budget.category }.sumOf { it.amountMinor }
            val remaining = budget.limitMinor - spent
            val utilization = if (budget.limitMinor > 0) ((spent * 1000.0) / budget.limitMinor).roundToInt() / 10.0 else 0.0
            BudgetStatus(
                budget = budget,
                spentMinor = spent,
                remainingMinor = remaining,
                utilizationPercent = utilization,
                dailyAllowanceMinor = if (remaining > 0) remaining / remainingDays else 0,
                overspent = spent > budget.limitMinor,
            )
        }
    }

    fun analyzeLoan(loan: LoanEntity): LoanAnalysis {
        val remaining = loan.totalInstallments?.let { max(0, it - loan.paidInstallments) }
        val remainingPayable = remaining?.let { it.toLong() * loan.emiMinor }
        val tenure = loan.totalInstallments
        val progress = if (tenure != null && tenure > 0) {
            min(100, ((loan.paidInstallments * 100.0) / tenure).roundToInt())
        } else {
            0
        }
        val completion = tenure?.let { addMonths(loan.startDate.take(7), max(0, it - 1)) }
        val paidOff = remaining != null && remaining == 0
        val principal = loan.principalMinor
        val rate = loan.annualInterestRate
        if (principal != null && rate != null && tenure != null) {
            val monthlyRate = rate / 12.0 / 100.0
            var balance: Long = principal
            repeat(loan.paidInstallments) {
                if (balance <= 0L) return@repeat
                val interest = (balance.toDouble() * monthlyRate).roundToLong()
                val principalPaid = max(0L, loan.emiMinor - interest)
                balance = max(0L, balance - principalPaid)
            }
            val nextInterest = if (balance > 0L) (balance.toDouble() * monthlyRate).roundToLong() else 0L
            val nextPrincipal = if (balance > 0L) min(balance, max(0L, loan.emiMinor - nextInterest)) else 0L
            return LoanAnalysis(
                remainingInstallments = remaining,
                outstandingPrincipalMinor = balance,
                totalRemainingPayableMinor = remainingPayable,
                estimatedCompletionMonth = completion,
                progressPercent = progress,
                nextInterestMinor = nextInterest,
                nextPrincipalMinor = nextPrincipal,
                paidOff = paidOff || balance == 0L,
                complete = true,
                note = "Calculated from principal, interest rate, and tenure.",
            )
        }
        return LoanAnalysis(
            remainingInstallments = remaining,
            outstandingPrincipalMinor = null,
            totalRemainingPayableMinor = remainingPayable,
            estimatedCompletionMonth = completion,
            progressPercent = progress,
            nextInterestMinor = null,
            nextPrincipalMinor = null,
            paidOff = paidOff,
            complete = false,
            note = "Outstanding principal omitted because principal, interest rate, or total tenure is not specified.",
        )
    }

    fun estimateEmi(principalMinor: Long, annualRate: Double, tenureMonths: Int): Long? {
        if (principalMinor <= 0L || tenureMonths <= 0) return null
        if (annualRate <= 0.0) return principalMinor / tenureMonths
        val monthlyRate = annualRate / 12.0 / 100.0
        val factor = Math.pow(1.0 + monthlyRate, tenureMonths.toDouble())
        val emi = principalMinor * monthlyRate * factor / (factor - 1.0)
        return emi.roundToLong()
    }

    private fun addMonths(month: String, months: Int): String? {
        val parts = month.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val monthNumber = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val total = year * 12 + (monthNumber - 1) + months
        val nextYear = total / 12
        val nextMonth = (total % 12) + 1
        return "%04d-%02d".format(nextYear, nextMonth)
    }

    fun simulateExtraRepayment(loan: LoanEntity, extraMonthlyMinor: Long): ExtraRepayment {
        val analysis = analyzeLoan(loan)
        val outstanding = analysis.outstandingPrincipalMinor
        val rate = loan.annualInterestRate
        if (!analysis.complete || outstanding == null || rate == null) {
            return ExtraRepayment(
                canSimulate = false,
                baselineMonths = 0,
                newMonths = 0,
                monthsSaved = 0,
                interestSavedMinor = 0,
                reasonIfUnavailable = "Add principal, annual interest rate, and total tenure to simulate extra payments.",
            )
        }
        val monthlyRate = rate / 12.0 / 100.0
        fun run(extra: Long): Pair<Int, Long> {
            var balance: Long = outstanding
            var months = 0
            var interestTotal = 0L
            while (balance > 0L && months < 600) {
                val interest = (balance.toDouble() * monthlyRate).roundToLong()
                val payment = min(balance + interest, loan.emiMinor + max(0L, extra))
                if (payment <= interest && monthlyRate > 0) break
                interestTotal += interest
                balance = max(0L, balance + interest - payment)
                months++
            }
            return months to interestTotal
        }
        val base = run(0)
        val accel = run(extraMonthlyMinor)
        return ExtraRepayment(
            canSimulate = true,
            baselineMonths = base.first,
            newMonths = accel.first,
            monthsSaved = max(0, base.first - accel.first),
            baselineInterestMinor = base.second,
            newInterestMinor = accel.second,
            interestSavedMinor = max(0, base.second - accel.second),
        )
    }

    fun savingsProgress(goal: SavingsGoalEntity): Double {
        if (goal.targetAmountMinor <= 0) return 0.0
        return min(100.0, (goal.currentSavedMinor * 1000.0 / goal.targetAmountMinor).roundToInt() / 10.0)
    }

    fun categoryTotals(transactions: List<TransactionEntity>, month: String): List<Pair<String, Long>> =
        transactions.filter { it.type == "expense" && it.date.startsWith(month) }
            .groupBy { it.category }
            .map { it.key to it.value.sumOf { tx -> tx.amountMinor } }
            .sortedByDescending { it.second }
}
