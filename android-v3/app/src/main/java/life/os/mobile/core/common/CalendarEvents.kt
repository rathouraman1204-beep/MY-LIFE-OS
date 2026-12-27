package life.os.mobile.core.common

import life.os.mobile.core.database.GoalEntity
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.ProjectEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import java.time.LocalDate
import java.time.YearMonth

data class CalendarEvent(
    val id: String,
    val date: String,
    val kind: String,
    val title: String,
    val detail: String,
)

object CalendarEvents {
    fun salaryDate(month: YearMonth, paymentDay: Int): LocalDate {
        val day = paymentDay.coerceIn(1, month.lengthOfMonth())
        return month.atDay(day)
    }

    fun eventsOn(
        date: String,
        tasks: List<TaskEntity>,
        loans: List<LoanEntity>,
        savings: List<SavingsGoalEntity>,
        goals: List<GoalEntity>,
        transactions: List<TransactionEntity>,
        salaryDay: Int?,
        salaryMinor: Long?,
        projects: List<ProjectEntity> = emptyList(),
    ): List<CalendarEvent> {
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull() ?: return emptyList()
        val events = mutableListOf<CalendarEvent>()
        tasks.filter { it.date == date }.forEach { task ->
            events += CalendarEvent("task:${task.id}", date, "task", task.title, listOfNotNull(task.startTime, task.endTime).joinToString("–").ifBlank { "Task" })
        }
        loans.filter { !FinanceMath.analyzeLoan(it).paidOff }.forEach { loan ->
            val due = salaryDate(YearMonth.from(parsed), loan.paymentDay)
            if (due.toString() == date) {
                events += CalendarEvent("emi:${loan.id}:$date", date, "emi", "EMI · ${loan.name}", Money.format(loan.emiMinor))
            }
        }
        if (salaryDay != null && salaryMinor != null && salaryMinor > 0) {
            val payDate = salaryDate(YearMonth.from(parsed), salaryDay).toString()
            if (payDate == date) {
                val recorded = transactions.any { it.date == date && it.incomeSource == "salary" }
                if (!recorded) {
                    events += CalendarEvent("salary:$date", date, "salary", "Salary expected", Money.format(salaryMinor))
                }
            }
        }
        transactions.filter { it.date == date && it.incomeSource == "salary" }.forEach { tx ->
            events += CalendarEvent("salary-tx:${tx.id}", date, "salary", tx.description, "${tx.incomeStatus ?: "received"} · ${Money.format(tx.amountMinor)}")
        }
        savings.filter { it.targetDate == date }.forEach { goal ->
            events += CalendarEvent("savings:${goal.id}", date, "savings", "Savings deadline · ${goal.name}", Money.format(goal.targetAmountMinor))
        }
        goals.filter { it.targetDate == date }.forEach { goal ->
            events += CalendarEvent("goal:${goal.id}", date, "goal", goal.title, "${goal.progressPercent}%")
        }
        projects.filter { it.deadline == date }.forEach { project ->
            events += CalendarEvent("project:${project.id}", date, "project", "Project deadline · ${project.title}", project.stage)
        }
        transactions.filter { it.date == date && it.type == "expense" && it.category.contains("Bill", ignoreCase = true) }.forEach { tx ->
            events += CalendarEvent("bill:${tx.id}", date, "bill", tx.description, Money.format(tx.amountMinor))
        }
        return events
    }

    fun datesWithEvents(
        month: YearMonth,
        tasks: List<TaskEntity>,
        loans: List<LoanEntity>,
        savings: List<SavingsGoalEntity>,
        goals: List<GoalEntity>,
        transactions: List<TransactionEntity>,
        salaryDay: Int?,
        salaryMinor: Long?,
        projects: List<ProjectEntity> = emptyList(),
    ): Set<String> {
        return (1..month.lengthOfMonth()).map { month.atDay(it).toString() }.filter { date ->
            eventsOn(date, tasks, loans, savings, goals, transactions, salaryDay, salaryMinor, projects).isNotEmpty()
        }.toSet()
    }
}
