package life.os.mobile.ui

import androidx.compose.ui.test.*
import life.os.mobile.core.common.DailyLogic
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.common.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class MoneyFlowTest : UiTest() {
    private fun balance(name: String) = FinanceMath.accountBalances(state.accounts, state.transactions).single { it.account.name == name }.balanceMinor
    private fun total() = DailyLogic.totalBalance(state.accounts, state.transactions)
    private fun spent() = FinanceMath.monthlyCashFlow(state.transactions, app.today.take(7)).expenseMinor

    @Test
    fun expenseFromTodayShowsInMoney() {
        start(seeded = false)
        tap("Add expense")
        rule.onNodeWithTag("expense-amount").performTextReplacement("99.50")
        tap("Save ${Money.format(99_50)}")
        await("saved") { state.transactions.size == 1 }
        tab("money")
        see(Money.format(-99_50))
        see("Food")
    }

    @Test
    fun editAndDeleteTransaction() {
        start("transactions")
        val before = total()
        tap("Lunch")
        type("Amount", "0")
        tap("Save changes")
        see("Enter an amount greater than 0.")
        type("Amount", "300")
        tap("Save changes")
        await("edited") { state.transactions.single { it.description == "Lunch" }.amountMinor == 300_00L }
        assertEquals(before - 60_00, total())
        tap("Lunch")
        tap("Delete transaction")
        tap("Delete")
        await("deleted") { state.transactions.none { it.description == "Lunch" } }
        assertEquals(before + 240_00, total())
    }

    @Test
    fun transferNeedsTwoAccountsAndIsNotSpending() {
        start("accounts", seeded = false)
        tap("Transfer money")
        see("You need a second account")
        tap("Add account")
        type("Account name", "Bank")
        type("Opening balance", "1000")
        tap("Save account")
        await("account") { state.accounts.size == 2 }
        type("Amount", "400")
        tap("Save transfer")
        await("transfer") { state.transactions.size == 1 }
        assertEquals(600_00L, balance("Bank"))
        assertEquals(400_00L, balance("Cash"))
        assertEquals(0L, spent())
    }

    @Test
    fun expectedIncomeStaysOutOfBalance() {
        start("money", seeded = false)
        tap("Income")
        type("Amount", "5000")
        tap("Freelance")
        tap("Expected")
        tap("Save income")
        await("income") { state.transactions.size == 1 }
        val tx = state.transactions.single()
        assertEquals("freelance", tx.incomeSource)
        assertEquals("expected", tx.incomeStatus)
        assertEquals(0L, total())
        see("more income expected", true)
    }

    @Test
    fun overallBudgetCanBeSet() {
        start("budgets", seeded = false)
        tap("Set budget")
        assertFalse(exists("__TOTAL__", true))
        type("Monthly limit", "10000")
        tap("Save budget")
        await("budget") { state.budgets.singleOrNull()?.category == "__TOTAL__" }
        see("Overall budget")
    }

    @Test
    fun emiPaymentAndLoanDeletionAskFirst() {
        start(seeded = false)
        db { app.repo.addLoan("Bike", 2_000_00, null, null, 12) }
        rule.runOnUiThread { life.os.mobile.MainActivity.pendingRoute = "emi" }
        tap("Record payment")
        see("Confirm payment")
        assertTrue(state.loanPayments.isEmpty())
        tap("Confirm payment")
        await("paid") { state.loans.single().paidInstallments == 1 }
        assertEquals(2_000_00L, spent())
        tap("Bike")
        tap("Delete loan")
        see("1 linked EMI expense", true)
        tap("Delete")
        await("deleted") { state.loans.isEmpty() && state.transactions.isEmpty() }
    }

    @Test
    fun savingsUseChosenAccountAndValidateWithdrawals() {
        start("savings")
        val cash = balance("Cash")
        val spentBefore = spent()
        tap("Add money")
        type("Amount", "1000")
        tap("Cash")
        tap("Add money")
        await("contributed") { state.savings.single().currentSavedMinor == 51_000_00L }
        assertEquals(cash - 1_000_00, balance("Cash"))
        assertEquals(spentBefore, spent())
        tap("Withdraw")
        type("Amount", "999999")
        tap("Withdraw")
        see("You can withdraw up to", true)
        assertEquals(51_000_00L, state.savings.single().currentSavedMinor)
    }

    @Test
    fun csvRoundTripAddsNothing() {
        start("transactions")
        val count = state.transactions.size
        app.vm.importTransactionsCsv(app.vm.exportTransactionsCsv())
        see("Imported 0.", true)
        assertEquals(count, state.transactions.size)
    }
}
