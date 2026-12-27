package life.os.mobile.core.common

import java.time.LocalDate

object InputRules {
    private val time = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    private val month = Regex("^\\d{4}-\\d{2}$")

    fun isoDate(value: String): Boolean = runCatching { LocalDate.parse(value) }.isSuccess

    fun isoMonth(value: String): Boolean = month.matches(value)

    fun clock(value: String): Boolean = value.isBlank() || time.matches(value)

    fun positiveAmount(value: String): Boolean = Money.parseToMinor(value) > 0

    fun required(value: String): Boolean = value.trim().isNotEmpty()
}
