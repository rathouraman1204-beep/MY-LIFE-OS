package life.os.mobile.core.common

import life.os.mobile.core.database.TransactionEntity
import java.time.YearMonth

object SalaryLedger {
    const val ExpectedDescription = "Salary expected"
    const val ReceivedDescription = "Salary received"

    fun isManagedSalary(tx: TransactionEntity): Boolean =
        tx.type == "income" &&
            tx.incomeSource == "salary" &&
            (tx.description == ExpectedDescription || tx.description == ReceivedDescription)

    fun managedRowForMonth(transactions: List<TransactionEntity>, month: String): TransactionEntity? =
        transactions.firstOrNull { isManagedSalary(it) && it.date.startsWith(month) }

    fun paymentDate(today: String, paymentDay: Int): String {
        val month = runCatching { YearMonth.parse(today.take(7)) }.getOrNull() ?: return today
        return CalendarEvents.salaryDate(month, paymentDay).toString()
    }
}
