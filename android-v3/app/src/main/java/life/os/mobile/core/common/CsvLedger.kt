package life.os.mobile.core.common

import life.os.mobile.core.database.TransactionEntity

data class ParsedCsvRow(
    val lineNumber: Int,
    val date: String,
    val type: String,
    val description: String,
    val category: String,
    val amountMinor: Long,
    val notes: String?,
    val accountName: String? = null,
    val toAccountName: String? = null,
    val essentiality: String? = null,
)

data class CsvImportResult(
    val validRows: List<ParsedCsvRow>,
    val errors: List<String>,
)

object CsvLedger {
    fun importHash(date: String, amountMinor: Long, accountId: String, description: String): String =
        "$date|$amountMinor|$accountId|${description.trim().lowercase()}"

    fun export(transactions: List<TransactionEntity>, accountNames: Map<String, String>): String {
        val headers = listOf("Date", "Type", "Description", "Category", "Amount", "Account", "ToAccount", "Essentiality", "Notes")
        val rows = transactions.map { tx ->
            listOf(
                tx.date,
                tx.type,
                tx.description,
                tx.category,
                "%.2f".format(tx.amountMinor / 100.0),
                accountNames[tx.accountId] ?: tx.accountId,
                tx.toAccountId?.let { accountNames[it] ?: it }.orEmpty(),
                tx.essentiality.orEmpty(),
                tx.notes.orEmpty(),
            )
        }
        return (listOf(headers) + rows).joinToString("\n") { row -> row.joinToString(",") { escape(it) } }
    }

    fun parse(csvText: String): CsvImportResult {
        val lines = csvText.split(Regex("\\r?\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return CsvImportResult(emptyList(), listOf("CSV file is empty."))
        val header = split(lines.first()).map { it.lowercase() }
        val dateIdx = header.indexOf("date")
        val typeIdx = header.indexOf("type")
        val descIdx = header.indexOf("description")
        val catIdx = header.indexOf("category")
        val amtIdx = header.indexOf("amount")
        val notesIdx = header.indexOf("notes")
        val accountIdx = header.indexOf("account")
        val toAccountIdx = header.indexOf("toaccount")
        val essentialIdx = header.indexOf("essentiality")
        if (dateIdx < 0 || descIdx < 0 || amtIdx < 0) {
            return CsvImportResult(emptyList(), listOf("CSV must include at least Date, Description, and Amount columns."))
        }
        val valid = mutableListOf<ParsedCsvRow>()
        val errors = mutableListOf<String>()
        for (i in 1 until lines.size) {
            val cells = split(lines[i])
            val lineNum = i + 1
            val rawDate = cells.getOrNull(dateIdx).orEmpty()
            if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(rawDate)) {
                errors += "Line $lineNum: Invalid date \"$rawDate\" (expected YYYY-MM-DD)."
                continue
            }
            val description = cells.getOrNull(descIdx).orEmpty()
            if (description.isBlank()) {
                errors += "Line $lineNum: Description is required."
                continue
            }
            val amountMinor = kotlin.math.abs(Money.parseToMinor(cells.getOrNull(amtIdx).orEmpty()))
            if (amountMinor <= 0) {
                errors += "Line $lineNum: Amount must be greater than zero."
                continue
            }
            val rawType = if (typeIdx >= 0) cells.getOrNull(typeIdx).orEmpty().lowercase() else "expense"
            val type = when (rawType) {
                "income", "transfer" -> rawType
                else -> "expense"
            }
            val category = (if (catIdx >= 0) cells.getOrNull(catIdx).orEmpty() else "").ifBlank {
                if (type == "income") "Other" else "General"
            }
            val notes = if (notesIdx >= 0) cells.getOrNull(notesIdx)?.ifBlank { null } else null
            val accountName = if (accountIdx >= 0) cells.getOrNull(accountIdx)?.ifBlank { null } else null
            val toAccountName = if (toAccountIdx >= 0) cells.getOrNull(toAccountIdx)?.ifBlank { null } else null
            val essentiality = if (essentialIdx >= 0) cells.getOrNull(essentialIdx)?.ifBlank { null } else null
            if (type == "transfer" && toAccountName.isNullOrBlank()) {
                errors += "Line $lineNum: Transfer needs a ToAccount."
                continue
            }
            valid += ParsedCsvRow(lineNum, rawDate, type, description, category, amountMinor, notes, accountName, toAccountName, essentiality)
        }
        return CsvImportResult(valid, errors)
    }

    private fun escape(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n')) "\"${value.replace("\"", "\"\"")}\"" else value

    private fun split(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    current.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (ch == ',' && !inQuotes) {
                result += current.toString().trim()
                current.clear()
            } else {
                current.append(ch)
            }
            i++
        }
        result += current.toString().trim()
        return result
    }
}
