package life.os.mobile.core.common

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Human-readable text for stored values. Stored values themselves are unchanged. */
object Labels {
    private fun fmt(p: String) = DateTimeFormatter.ofPattern(p, Locale.ENGLISH)
    private val overrides = mapOf(
        "__TOTAL__" to "Overall budget",
        "todo" to "To do",
        "side_business" to "Side business",
        "custom_days" to "Chosen days",
        "short_term" to "Short term",
        "long_term" to "Long term",
        "half" to "Half day",
        "none" to "Never",
        "all" to "All",
    )

    fun of(value: String): String = overrides[value]
        ?: value.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.ENGLISH) }

    fun date(iso: String): String = parse(iso)?.format(fmt("d MMM yyyy")) ?: iso
    fun shortDate(iso: String): String = parse(iso)?.format(fmt("d MMM")) ?: iso
    fun dayDate(iso: String): String = parse(iso)?.format(fmt("EEE, d MMM")) ?: iso
    fun weekday(iso: String): String = parse(iso)?.format(fmt("EEE")) ?: iso
    fun month(month: String): String = runCatching { YearMonth.parse(month).format(fmt("MMMM yyyy")) }.getOrDefault(month)
    fun shortMonth(month: String): String = runCatching { YearMonth.parse(month).format(fmt("MMM yyyy")) }.getOrDefault(month)
    fun monthName(month: String): String = runCatching { YearMonth.parse(month).format(fmt("MMM")) }.getOrDefault(month)
    fun time(hhmm: String): String = runCatching { LocalTime.parse(hhmm).format(fmt("h:mm a")) }.getOrDefault(hhmm)

    fun relative(iso: String, today: String): String {
        val d = parse(iso) ?: return iso
        val t = parse(today) ?: return date(iso)
        return when (ChronoUnit.DAYS.between(t, d)) {
            0L -> "Today"
            -1L -> "Yesterday"
            1L -> "Tomorrow"
            else -> if (d.year == t.year) dayDate(iso) else date(iso)
        }
    }

    fun timeRange(start: String?, end: String?): String? = when {
        start.isNullOrBlank() -> null
        end.isNullOrBlank() -> time(start)
        else -> "${time(start)} – ${time(end)}" + if (PlannerMath.timeToMinutes(end) <= PlannerMath.timeToMinutes(start)) " (+1 day)" else ""
    }

    fun duration(minutes: Int): String = when {
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0 -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }

    fun timer(ms: Long): String {
        val s = (ms.coerceAtLeast(0) / 1000)
        return if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
        else "%02d:%02d".format(Locale.ROOT, s / 60, s % 60)
    }

    fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

    fun percent(value: Double): String = "${Math.round(value)}%"

    fun ordinal(day: Int): String = day.toString() + when {
        day in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }

    fun instantTime(iso: String, timezone: String): String =
        runCatching { Instant.parse(iso).atZone(LifeOsTime.zone(timezone)).format(fmt("h:mm a")) }.getOrDefault("")

    private fun parse(iso: String) = runCatching { LocalDate.parse(iso) }.getOrNull()
}
