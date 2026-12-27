package life.os.mobile

import life.os.mobile.core.common.CalendarEvents
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.common.InputRules
import life.os.mobile.core.common.ReminderDigest
import life.os.mobile.core.common.SalaryLedger
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductIntegrationTest {
    @Test
    fun salaryEmiSavingsAndTasksShareOneDay() {
        val salary = tx("salary", "income", 40_000_00, "salary", "expected", "2026-12-31")
        val emi = tx("emi", "expense", 8_000_00, null, null, "2026-12-31")
        val loan = LoanEntity("loan", "Bike", null, 80_000_00, 12.0, 8_000_00, 12, 2, "2026-01-31", 31, "cash", null, false, "t", "t")
        val goal = SavingsGoalEntity("save", "Emergency", "General", 20_000_00, 5_000_00, 2_000_00, "2026-12-31", "vault", null, false, "t", "t")
        val task = TaskEntity("task", "Pay bills", "Personal", "high", "todo", "2026-12-31", "2026-12-31", null, null, false, "task", "none", null, null, 0, false, "t", "t")

        val events = CalendarEvents.eventsOn(
            "2026-12-31", listOf(task), listOf(loan), listOf(goal), emptyList(), listOf(salary, emi), 31, 40_000_00,
        )
        assertTrue(events.any { it.kind == "task" })
        assertTrue(events.any { it.kind == "emi" })
        assertTrue(events.any { it.kind == "salary" })
        assertTrue(events.any { it.kind == "savings" })
        assertFalse(events.any { it.id == "salary:2026-12-31" })

        val reminders = ReminderDigest.forDate("2026-12-31", listOf(task), listOf(loan), listOf(goal), listOf(salary), 31, 40_000_00)
        assertEquals(4, reminders.size)
        assertTrue(ReminderDigest.notificationText(reminders)!!.contains("EMI"))

        val cash = AccountEntity("cash", "Cash", "cash", null, 10_000_00, "#fff", false, false, "t", "t")
        val vault = AccountEntity("vault", "Savings", "savings", null, 0, "#fff", false, false, "t", "t")
        val transfer = TransactionEntity(
            "move", "transfer", 5_000_00, "cash", "vault", "Savings", null, null,
            "2026-12-31", "t", "Savings · Emergency", "savings:save", false, "none", null, null, null, false, "t", "t",
        )
        val received = salary.copy(incomeStatus = "received", description = SalaryLedger.ReceivedDescription, amountMinor = 40_000_00)
        val flow = FinanceMath.monthlyCashFlow(listOf(received, emi, transfer), "2026-12")
        assertEquals(40_000_00L, flow.incomeMinor)
        assertEquals(8_000_00L, flow.expenseMinor)
        val balances = FinanceMath.accountBalances(listOf(cash, vault), listOf(received, emi, transfer)).associateBy { it.account.id }
        assertEquals(37_000_00L, balances.getValue("cash").balanceMinor)
        assertEquals(5_000_00L, balances.getValue("vault").balanceMinor)
    }

    @Test
    fun validationRejectsBadDatesTimesAndAmounts() {
        assertTrue(InputRules.isoDate("2026-02-28"))
        assertFalse(InputRules.isoDate("31-02-2026"))
        assertTrue(InputRules.clock("22:30"))
        assertFalse(InputRules.clock("25:00"))
        assertTrue(InputRules.positiveAmount("120.50"))
        assertFalse(InputRules.positiveAmount("0"))
        assertEquals("2026-02-28", CalendarEvents.salaryDate(java.time.YearMonth.of(2026, 2), 31).toString())
    }

    private fun tx(id: String, type: String, amount: Long, source: String?, status: String?, date: String) = TransactionEntity(
        id, type, amount, "cash", null, if (type == "expense") "EMI & Debt" else "Salary", source,
        if (type == "expense") "essential" else null, date, "t", id, null, false, "none", status,
        if (status == "expected") amount else null, null, false, "t", "t",
    )
}
