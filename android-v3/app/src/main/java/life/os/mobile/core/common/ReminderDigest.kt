package life.os.mobile.core.common

import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import java.time.LocalDate
import java.time.YearMonth

data class DayReminder(
    val kind: String,
    val title: String,
    val detail: String,
)

object ReminderDigest {
    fun forDate(
        date: String,
        tasks: List<TaskEntity>,
        loans: List<LoanEntity>,
        savings: List<SavingsGoalEntity>,
        transactions: List<TransactionEntity>,
        salaryDay: Int?,
        salaryMinor: Long?,
    ): List<DayReminder> {
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull() ?: return emptyList()
        val reminders = mutableListOf<DayReminder>()
        tasks.filter { it.date == date && it.status != "done" }.forEach { task ->
            reminders += DayReminder("task", task.title, listOfNotNull(task.startTime, task.endTime).joinToString("–").ifBlank { "Open task" })
        }
        loans.filter { !FinanceMath.analyzeLoan(it).paidOff }.forEach { loan ->
            val due = CalendarEvents.salaryDate(YearMonth.from(parsed), loan.paymentDay).toString()
            if (due == date) reminders += DayReminder("emi", "EMI · ${loan.name}", Money.format(loan.emiMinor))
        }
        if (salaryDay != null && salaryMinor != null && salaryMinor > 0) {
            val payDate = CalendarEvents.salaryDate(YearMonth.from(parsed), salaryDay).toString()
            if (payDate == date) {
                val received = transactions.any { it.date == date && it.incomeSource == "salary" && it.incomeStatus != "expected" }
                reminders += DayReminder("salary", if (received) "Salary received" else "Salary day", Money.format(salaryMinor))
            }
        }
        savings.filter { it.targetDate == date }.forEach { goal ->
            reminders += DayReminder("savings", "Savings deadline · ${goal.name}", Money.format(goal.targetAmountMinor))
        }
        return reminders
    }

    fun notificationText(reminders: List<DayReminder>): String? {
        if (reminders.isEmpty()) return null
        val tasks = reminders.count { it.kind == "task" }
        val money = reminders.filter { it.kind != "task" }.joinToString(", ") { it.title }
        return listOfNotNull(
            tasks.takeIf { it > 0 }?.let { "$it open task${if (it == 1) "" else "s"}" },
            money.ifBlank { null },
        ).joinToString(" · ")
    }
}
