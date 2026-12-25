package life.os.mobile.core.common

import java.time.LocalDate

data class TimeSpan(
    val id: String,
    val date: String,
    val startTime: String?,
    val endTime: String?,
    val crossesMidnight: Boolean = false,
)

data class ResolvedInterval(
    val start: Long,
    val end: Long,
    val crossesMidnight: Boolean,
)

object PlannerMath {
    fun addDays(isoDate: String, days: Long): String =
        LocalDate.parse(isoDate).plusDays(days).toString()

    fun timeToMinutes(hhmm: String): Int {
        val parts = hhmm.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return hour * 60 + minute
    }

    fun resolveBlockInterval(block: TimeSpan): ResolvedInterval? {
        val startTime = block.startTime ?: return null
        val endTime = block.endTime ?: return null
        val date = runCatching { LocalDate.parse(block.date) }.getOrNull() ?: return null
        val dayStartMin = date.toEpochDay() * 1440
        val startOffset = timeToMinutes(startTime)
        var endOffset = timeToMinutes(endTime)
        val crosses = block.crossesMidnight || endOffset <= startOffset
        if (crosses) endOffset += 1440
        return ResolvedInterval(dayStartMin + startOffset, dayStartMin + endOffset, crosses)
    }

    fun formatDuration(startTime: String?, endTime: String?, crossesMidnight: Boolean): String {
        if (startTime.isNullOrBlank() || endTime.isNullOrBlank()) return ""
        val start = timeToMinutes(startTime)
        var end = timeToMinutes(endTime)
        if (crossesMidnight || end <= start) end += 1440
        val diff = end - start
        val hours = diff / 60
        val minutes = diff % 60
        return when {
            hours == 0 -> "${minutes}m"
            minutes == 0 -> "${hours}h"
            else -> "${hours}h ${minutes}m"
        }
    }

    fun detectConflicts(blocks: List<TimeSpan>): List<Pair<String, String>> {
        val resolved = blocks.mapNotNull { block ->
            resolveBlockInterval(block)?.let { block.id to it }
        }.sortedBy { it.second.start }
        val conflicts = mutableListOf<Pair<String, String>>()
        for (i in resolved.indices) {
            val a = resolved[i]
            for (j in i + 1 until resolved.size) {
                val b = resolved[j]
                if (b.second.start >= a.second.end) break
                conflicts += a.first to b.first
            }
        }
        return conflicts
    }

    fun weekBounds(isoDate: String): Pair<String, String> {
        val date = LocalDate.parse(isoDate)
        val mondayOffset = (date.dayOfWeek.value + 6) % 7
        val start = date.minusDays(mondayOffset.toLong())
        return start.toString() to start.plusDays(6).toString()
    }

    fun daysRemainingInMonth(today: String, month: String): Int {
        val current = LocalDate.parse(today)
        if (!today.startsWith(month)) {
            val monthDate = LocalDate.parse("$month-01")
            return monthDate.lengthOfMonth()
        }
        return (current.lengthOfMonth() - current.dayOfMonth + 1).coerceAtLeast(1)
    }
}
