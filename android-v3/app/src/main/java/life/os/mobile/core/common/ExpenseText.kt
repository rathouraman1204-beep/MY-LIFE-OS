package life.os.mobile.core.common

data class ExpenseDraft(
    val amount: String,
    val category: String,
    val note: String,
)

object ExpenseText {
    private val fuelLabel = Regex("^(?:petrol|diesel|fuel|gasoline|refuel)$", RegexOption.IGNORE_CASE)
    private val foodLabel = Regex(
        "^(?:food|meal|lunch|dinner|breakfast|tea|coffee|chai|snacks?|zomato|swiggy|soup|noodles|pizza|sandwich|burger|momos|samosa|biryani|juice|milk|water|fruit|rice|roti|paratha|dosa|idli|maggi|eggs?|salad|bread|pasta|ice cream|chicken soup|tomato soup|veg soup)$",
        RegexOption.IGNORE_CASE,
    )

    fun read(text: String, currency: String): ExpenseDraft? {
        val line = text.trim()
        val matches = Regex("(?:^|\\s)(₹|\\$|€|£|INR|USD|EUR|GBP)?\\s*(\\d+(?:\\.\\d{1,2})?)(?=\\s|$)", RegexOption.IGNORE_CASE)
            .findAll(line)
            .toList()
        if (matches.size != 1) return null
        val match = matches.first()
        val symbol = match.groupValues[1].uppercase()
        val currencies = mapOf("₹" to "INR", "$" to "USD", "€" to "EUR", "£" to "GBP")
        if (symbol.isNotBlank() && (currencies[symbol] ?: symbol) != currency.uppercase()) return null
        val amount = match.groupValues[2]
        if (Money.parseToMinor(amount) <= 0) return null
        val note = line.replace(match.value, " ").replace(Regex("\\s+"), " ").trim()
        if (Regex("[0-9₹$€£]|\\b(?:inr|usd|eur|gbp)\\b", RegexOption.IGNORE_CASE).containsMatchIn(note)) return null
        val words = note.split(Regex("[^a-z]+", RegexOption.IGNORE_CASE)).filter { it.isNotBlank() }
        val fuel = words.any { fuelLabel.matches(it) }
        val food = foodLabel.matches(note.replace(Regex("^for ", RegexOption.IGNORE_CASE), "")) || words.any { foodLabel.matches(it) }
        val category = when {
            fuel && food -> "General"
            fuel -> "Transport"
            food -> "Dining & Coffee"
            else -> "General"
        }
        return ExpenseDraft(amount, category, note)
    }
}
