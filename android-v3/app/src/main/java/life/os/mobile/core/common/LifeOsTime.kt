package life.os.mobile.core.common

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object LifeOsTime {
    fun zone(timezone: String): ZoneId =
        runCatching { ZoneId.of(timezone) }.getOrDefault(ZoneId.of("Asia/Kolkata"))

    fun nowIso(): String = Instant.now().toString()

    fun todayIso(timezone: String): String =
        LocalDate.now(zone(timezone)).toString()

    fun monthIso(timezone: String): String = todayIso(timezone).take(7)

    fun greeting(timezone: String): String {
        val hour = LocalTime.now(zone(timezone)).hour
        return when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    fun readableDate(isoDate: String): String {
        val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
        return date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH))
    }

    fun clock(timezone: String): String =
        LocalTime.now(zone(timezone)).format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
}
