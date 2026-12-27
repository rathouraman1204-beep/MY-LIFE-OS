package life.os.mobile

import life.os.mobile.core.common.CalendarEvents
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class FinanceWorkflowTest {
    @Test
    fun salaryEmiSavingsAndTransfersStayConsistent() {
        val cash = AccountEntity("cash", "Cash", "cash", null, 50_000_00, "#fff", false, false, "t", "t")
        val salary = tx("s1", "income", 40_000_00, "cash", "salary", "received")
        val emi = tx("e1", "expense", 8_000_00, "cash", null, null)
        val save = tx("v1", "expense", 5_000_00, "cash", null, null)
        val transfer = tx("t1", "transfer", 2_000_00, "cash", null, null, "bank")
        val bank = AccountEntity("bank", "Bank", "bank", null, 0, "#fff", false, false, "t", "t")
        val balances = FinanceMath.accountBalances(listOf(cash, bank), listOf(salary, emi, save, transfer)).associateBy { it.account.id }
        assertEquals(75_000_00L, balances.getValue("cash").balanceMinor)
        assertEquals(2_000_00L, balances.getValue("bank").balanceMinor)
        val flow = FinanceMath.monthlyCashFlow(listOf(salary, emi, save, transfer), "2026-12")
        assertEquals(40_000_00L, flow.incomeMinor)
        assertEquals(13_000_00L, flow.expenseMinor)
        assertEquals(67.5, flow.savingsRatePercent, 0.0)
        val whatIf = FinanceMath.whatIfSurplus(40_000_00, 8_000_00, 5_000_00, 0, 0, 0, 0, 0)
        assertEquals(27_000_00L, whatIf.first)

        val loan = LoanEntity("loan", "Bike", null, 80_000_00, 12.0, 8_000_00, 12, 1, "2026-01-10", 10, "cash", null, false, "t", "t")
        val analysis = FinanceMath.analyzeLoan(loan)
        assertTrue(analysis.complete)
        assertEquals(11, analysis.remainingInstallments)

        val goal = SavingsGoalEntity("g", "Emergency", "General", 20_000_00, 5_000_00, 2_000_00, "2026-12-31", null, null, false, "t", "t")
        assertEquals(25.0, FinanceMath.savingsProgress(goal), 0.0)

        val payDay = CalendarEvents.salaryDate(YearMonth.of(2026, 2), 31).toString()
        assertEquals("2026-02-28", payDay)
        assertEquals("2026-02-28", payDay)
    }

    private fun tx(
        id: String,
        type: String,
        amount: Long,
        account: String,
        source: String?,
        status: String?,
        to: String? = null,
    ) = TransactionEntity(
        id, type, amount, account, to, "General", source, if (type == "expense") "essential" else null,
        "2026-12-08", "t", type, null, false, "none", status, null, null, false, "t", "t",
    )
}
