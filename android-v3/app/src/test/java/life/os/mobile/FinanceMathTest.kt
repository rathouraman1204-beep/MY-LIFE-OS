package life.os.mobile

import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.TransactionEntity
import org.junit.Assert.assertEquals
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
