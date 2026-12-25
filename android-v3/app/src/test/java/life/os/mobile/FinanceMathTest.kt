package life.os.mobile

import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceMathTest {
    @Test
    fun transfersDoNotCountAsIncomeOrExpense() {
        val cash = AccountEntity("cash", "Cash", "cash", null, 10000, "#fff", false, false, "t", "t")
        val bank = AccountEntity("bank", "Bank", "bank", null, 0, "#fff", false, false, "t", "t")
        val txs = listOf(
            tx("1", "income", 5000, "cash"),
            tx("2", "expense", 2000, "cash"),
            tx("3", "transfer", 3000, "cash", "bank"),
        )
        val balances = FinanceMath.accountBalances(listOf(cash, bank), txs).associateBy { it.account.id }
        assertEquals(10000L, balances.getValue("cash").balanceMinor)
        assertEquals(3000L, balances.getValue("bank").balanceMinor)
        val flow = FinanceMath.monthlyCashFlow(txs, "2026-12")
        assertEquals(5000L, flow.incomeMinor)
        assertEquals(2000L, flow.expenseMinor)
        assertEquals(3000L, flow.surplusMinor)
    }

    @Test
    fun loanAnalysisUsesAmortizationWhenPrincipalRateAndTenureExist() {
        val loan = LoanEntity(
            id = "loan",
            name = "Bike",
            lender = "Bank",
            principalMinor = 100_000_00,
            annualInterestRate = 12.0,
            emiMinor = 8_884_88,
            totalInstallments = 12,
            paidInstallments = 2,
            startDate = "2026-01-10",
            paymentDay = 10,
            linkedAccountId = null,
            notes = null,
            isDemo = false,
            createdAt = "t",
            updatedAt = "t",
        )
        val analysis = FinanceMath.analyzeLoan(loan)
        assertTrue(analysis.complete)
        assertEquals(10, analysis.remainingInstallments)
        assertEquals("2026-12", analysis.estimatedCompletionMonth)
        assertNotNull(analysis.outstandingPrincipalMinor)
        assertTrue((analysis.outstandingPrincipalMinor ?: 0) < 100_000_00)
        assertNotNull(analysis.nextInterestMinor)
        val estimated = FinanceMath.estimateEmi(100_000_00, 12.0, 12)
        assertNotNull(estimated)
        val extra = FinanceMath.simulateExtraRepayment(loan, 2_000_00)
        assertTrue(extra.canSimulate)
        assertTrue(extra.monthsSaved >= 0)
    }

    @Test
    fun incompleteLoanDoesNotInventOutstandingPrincipal() {
        val loan = LoanEntity(
            id = "loan",
            name = "Phone",
            lender = null,
            principalMinor = null,
            annualInterestRate = null,
            emiMinor = 250000,
            totalInstallments = 10,
            paidInstallments = 3,
            startDate = "2026-03-01",
            paymentDay = 1,
            linkedAccountId = null,
            notes = null,
            isDemo = false,
            createdAt = "t",
            updatedAt = "t",
        )
        val analysis = FinanceMath.analyzeLoan(loan)
        assertEquals(false, analysis.complete)
        assertEquals(null, analysis.outstandingPrincipalMinor)
        assertEquals(7, analysis.remainingInstallments)
        assertEquals(1_750_000L, analysis.totalRemainingPayableMinor)
    }

    private fun tx(id: String, type: String, amount: Long, account: String, to: String? = null) = TransactionEntity(
        id = id,
        type = type,
        amountMinor = amount,
        accountId = account,
        toAccountId = to,
        category = "General",
        incomeSource = if (type == "income") "other" else null,
        essentiality = if (type == "expense") "discretionary" else null,
        date = "2026-12-08",
        occurredAt = "t",
        description = type,
        notes = null,
        isRecurring = false,
        recurrenceRule = "none",
        incomeStatus = if (type == "income") "received" else null,
        expectedAmountMinor = null,
        importHash = null,
        isDemo = false,
        createdAt = "t",
        updatedAt = "t",
    )
}
