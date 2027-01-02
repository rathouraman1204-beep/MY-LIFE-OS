package life.os.mobile.jarvis

import life.os.mobile.core.common.Defaults
import life.os.mobile.core.common.Money
import life.os.mobile.core.database.AccountEntity
import java.time.LocalDate

data class FinanceDraft(
    val type: String,
    val amountMinor: Long,
    val category: String,
    val description: String,
    val date: String,
    val accountId: String?,
    val toAccountId: String?,
    val ambiguous: Boolean,
    val detail: String,
)

/** On-device parser. It never saves. Ambiguous money phrases stay unconfirmed. */
object FinanceSpeech {
    private val amountPattern = Regex("""(?:₹|rs\.?|inr)?\s*(\d+(?:\.\d{1,2})?)\s*(?:rupees?|rs\.?|inr)?""", RegexOption.IGNORE_CASE)
    private val categories = listOf(
        "Dining & Coffee" to listOf("food", "lunch", "dinner", "breakfast", "coffee", "tea", "restaurant", "snack", "meal"),
        "Groceries" to listOf("grocery", "groceries", "vegetable", "vegetables", "milk"),
        "Transport" to listOf("petrol", "diesel", "fuel", "uber", "ola", "metro", "bus", "cab", "auto"),
        "Health & Fitness" to listOf("gym", "medicine", "doctor", "pharmacy", "fitness", "membership"),
        "Housing & Rent" to listOf("rent", "housing"),
        "Utilities & Internet" to listOf("electricity", "internet", "wifi", "recharge", "utility"),
        "Education & Books" to listOf("book", "books", "course", "tuition"),
        "Software & Tools" to listOf("software", "subscription", "domain"),
        "Personal & Leisure" to listOf("movie", "shopping", "clothes"),
    )

    fun parse(raw: String, today: String, accounts: List<AccountEntity>): FinanceDraft? {
        val text = raw.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return null
        val lower = text.lowercase()
        val moneyVerb = listOf("spent", "spend", "paid", "pay", "expense", "bought", "received", "income", "salary", "transfer", "moved", "add ", "record ").any { it in lower }
        val hasAmount = amountPattern.containsMatchIn(lower)
        val categoryHit = categories.any { (_, words) -> words.any { word -> Regex("\\b$word\\b").containsMatchIn(lower) } }
        if (!moneyVerb && !(hasAmount && categoryHit)) return null

        val amounts = amountPattern.findAll(lower).map { it.groupValues[1] }.distinct().toList()
        if (amounts.isEmpty()) {
            return FinanceDraft("expense", 0, "General", text, today, null, null, true, "I need one clear amount before saving anything.")
        }
        if (amounts.size > 1) {
            return FinanceDraft("expense", 0, "General", text, today, null, null, true, "More than one amount was found. Edit the transaction before saving.")
        }
        val amountMinor = Money.parseToMinor(amounts.single())
        if (amountMinor <= 0) {
            return FinanceDraft("expense", 0, "General", text, today, null, null, true, "The amount is not clear enough to save.")
        }

        val type = when {
            Regex("""\b(transfer|moved|move)\b""").containsMatchIn(lower) -> "transfer"
            Regex("""\b(received|income|salary|got paid)\b""").containsMatchIn(lower) -> "income"
            Regex("""\b(spent|spend|paid|pay|expense|bought|add|record)\b""").containsMatchIn(lower) -> "expense"
            else -> ""
        }
        if (type.isEmpty()) {
            return FinanceDraft("expense", amountMinor, "General", text, today, null, null, true, "Say whether this is an expense, income, or transfer.")
        }

        val date = when {
            "yesterday" in lower -> LocalDate.parse(today).minusDays(1).toString()
            else -> today
        }
        val category = categoryFor(lower, type)
        val description = descriptionFor(text, amounts.single(), category)
        if (type == "transfer") {
            val matched = accounts.filter { lower.contains(it.name.lowercase()) }
            if (matched.size < 2) {
                return FinanceDraft(type, amountMinor, "Transfer", description, date, matched.getOrNull(0)?.id, matched.getOrNull(1)?.id, true, "Name both accounts for a transfer.")
            }
            return FinanceDraft(type, amountMinor, "Transfer", description, date, matched[0].id, matched[1].id, false, "Transfer ready to confirm.")
        }
        val account = accounts.singleOrNull { lower.contains(it.name.lowercase()) }?.id
        return FinanceDraft(type, amountMinor, category, description, date, account, null, false, "Ready to confirm.")
    }

    private fun categoryFor(lower: String, type: String): String {
        if (type == "income") return "Income"
        categories.firstOrNull { (_, words) -> words.any { Regex("\\b$it\\b").containsMatchIn(lower) } }?.let { return it.first }
        return Defaults.expenseCategories.last()
    }

    private fun descriptionFor(text: String, amount: String, category: String): String {
        val cleaned = text
            .replace(Regex("""(?i)\b(i|please|jarvis|spent|spend|paid|pay|add|record|received|income|salary|transfer|moved|rupees?|rs|inr|yesterday|today|on|for)\b"""), " ")
            .replace(amount, " ")
            .replace("₹", " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', ',')
        return cleaned.ifBlank { category }
    }
}
