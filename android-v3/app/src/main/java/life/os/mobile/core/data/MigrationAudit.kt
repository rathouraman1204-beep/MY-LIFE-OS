package life.os.mobile.core.data

import org.json.JSONObject

data class MigrationAuditReport(
    val sourceCounts: Map<String, Int>,
    val unsupportedKeys: List<String>,
    val missingIds: List<String>,
    val brokenLinks: List<String>,
    val duplicateIds: List<String>,
) {
    fun summary(): String {
        val counts = sourceCounts.entries.joinToString(", ") { "${it.key} ${it.value}" }
        return "Backup counts: $counts. Unsupported keys: ${unsupportedKeys.ifEmpty { listOf("none") }.joinToString()}. Missing ids: ${missingIds.size}. Broken links: ${brokenLinks.size}. Duplicate ids: ${duplicateIds.size}."
    }
}

object MigrationAudit {
    val supportedTables = listOf(
        "preferences", "accounts", "transactions", "budgets", "loans", "loanPayments",
        "savingsGoals", "savingsContributions", "subjects", "learningNodes", "studySessions",
        "codingItems", "projects", "habits", "habitLogs", "goals", "journalEntries", "tasks",
        "workDays", "workSettings",
    )

    fun inspect(raw: String): MigrationAuditReport {
        val root = JSONObject(raw)
        require(root.optString("app") == "LIFE_OS") { "This file is not a LIFE OS backup." }
        val data = root.getJSONObject("data")
        val counts = linkedMapOf<String, Int>()
        val missing = mutableListOf<String>()
        val duplicates = mutableListOf<String>()
        val ids = mutableMapOf<String, MutableSet<String>>()

        supportedTables.forEach { table ->
            val array = data.optJSONArray(table)
            counts[table] = array?.length() ?: 0
            val seen = mutableSetOf<String>()
            if (array != null) {
                for (i in 0 until array.length()) {
                    val row = array.optJSONObject(i) ?: continue
                    val id = row.optString("id")
                    if (id.isBlank() && table != "preferences" && table != "workSettings") {
                        missing += "$table row $i has no id"
                    } else if (id.isNotBlank() && !seen.add(id)) {
                        duplicates += "$table $id"
                    }
                }
            }
            ids[table] = seen
        }

        val unsupported = data.keys().asSequence().filter { it !in supportedTables }.toList()
        val broken = mutableListOf<String>()
        fun link(table: String, field: String, parent: String) {
            val array = data.optJSONArray(table) ?: return
            val parents = ids[parent].orEmpty()
            for (i in 0 until array.length()) {
                val row = array.optJSONObject(i) ?: continue
                val value = row.optString(field)
                if (value.isNotBlank() && value !in parents) broken += "$table ${row.optString("id")} $field $value"
            }
        }
        link("transactions", "accountId", "accounts")
        link("loanPayments", "loanId", "loans")
        link("savingsContributions", "goalId", "savingsGoals")
        link("habitLogs", "habitId", "habits")
        link("learningNodes", "subjectId", "subjects")
        link("studySessions", "subjectId", "subjects")
        return MigrationAuditReport(counts, unsupported, missing, broken, duplicates)
    }
}
