package life.os.mobile

import life.os.mobile.core.database.AccountEntity
import life.os.mobile.jarvis.FinanceSpeech
import life.os.mobile.jarvis.SearchNeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisAiTest {
    private val cash = AccountEntity("cash", "Cash", "cash", null, 0, "#fff", false, false, "2027-01-02", "2027-01-02")
    private val bank = AccountEntity("bank", "Bank", "bank", null, 0, "#fff", false, false, "2027-01-02", "2027-01-02")

    @Test
    fun parsesClearExpensePhrases() {
        val food = FinanceSpeech.parse("I spent 250 rupees on food.", "2027-01-02", listOf(cash))!!
        assertEquals("expense", food.type)
        assertEquals(25000, food.amountMinor)
        assertEquals("Dining & Coffee", food.category)
        assertFalse(food.ambiguous)

        val petrol = FinanceSpeech.parse("Add 80 rupees petrol expense.", "2027-01-02", listOf(cash))!!
        assertEquals(8000, petrol.amountMinor)
        assertEquals("Transport", petrol.category)

        val gym = FinanceSpeech.parse("I paid 1200 for gym membership.", "2027-01-02", listOf(cash))!!
        assertEquals("Health & Fitness", gym.category)

        val groceries = FinanceSpeech.parse("Record 500 rupees for groceries yesterday.", "2027-01-02", listOf(cash))!!
        assertEquals("2027-01-01", groceries.date)
        assertEquals("Groceries", groceries.category)
    }

    @Test
    fun refusesAmbiguousMoneyAndIgnoresOrdinaryChat() {
        assertNull(FinanceSpeech.parse("What is a good Python book?", "2027-01-02", listOf(cash)))
        val unclear = FinanceSpeech.parse("I spent 250 and 80 rupees on food.", "2027-01-02", listOf(cash))!!
        assertTrue(unclear.ambiguous)
        val transfer = FinanceSpeech.parse("Transfer 1000 rupees from Cash to Bank.", "2027-01-02", listOf(cash, bank))!!
        assertEquals("transfer", transfer.type)
        assertFalse(transfer.ambiguous)
    }

    @Test
    fun searchesOnlyPublicCurrentQuestions() {
        assertEquals("web", SearchNeed.lookup("What are the latest NVIDIA announcements?"))
        assertEquals("", SearchNeed.lookup("How much did I spend on food?"))
        assertEquals("", SearchNeed.lookup("Explain a binary tree"))
    }
}
