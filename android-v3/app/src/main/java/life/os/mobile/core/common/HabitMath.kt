package life.os.mobile.core.common

data class HabitStats(
    val currentStreak: Int,
    val longestStreak: Int,
    val weeklyCompleted: Int,
    val weeklyTarget: Int,
    val todayStatus: String,
)

object HabitMath {
    fun compute(
        habitId: String,
        frequency: String,
        targetDaysPerWeek: Int,
        scheduledDays: Int,
        logs: List<Pair<String, String>>,
        todayIso: String,
    ): HabitStats {
        val byDate = logs.filter { true }.associate { it.first to it.second }
        val todayStatus = byDate[todayIso] ?: "none"
        var currentStreak = 0
        var cursor = if (todayStatus == "none") PlannerMath.addDays(todayIso, -1) else todayIso
        repeat(365) {
            when (byDate[cursor]) {
                "completed" -> {
                    currentStreak++
                    cursor = PlannerMath.addDays(cursor, -1)
                }
                "skipped" -> cursor = PlannerMath.addDays(cursor, -1)
                else -> return@compute HabitStats(currentStreak, 0, 0, 0, todayStatus).let { partial ->
                    finish(partial.currentStreak, byDate, todayIso, frequency, targetDaysPerWeek, scheduledDays, todayStatus)
                }
            }
        }
        return finish(currentStreak, byDate, todayIso, frequency, targetDaysPerWeek, scheduledDays, todayStatus)
    }

    private fun finish(
        currentStreak: Int,
        byDate: Map<String, String>,
        todayIso: String,
        frequency: String,
        targetDaysPerWeek: Int,
        scheduledDays: Int,
        todayStatus: String,
    ): HabitStats {
        val sorted = byDate.keys.sorted()
        var longest = 0
        var running = 0
        var previous: String? = null
        for (date in sorted) {
            if (previous != null && PlannerMath.addDays(previous, 1) != date) running = 0
            when (byDate[date]) {
                "completed" -> {
                    running++
                    if (running > longest) longest = running
                }
                "skipped" -> Unit
                else -> running = 0
            }
            previous = date
        }
        var weeklyCompleted = 0
        repeat(7) { offset ->
            if (byDate[PlannerMath.addDays(todayIso, -offset.toLong())] == "completed") weeklyCompleted++
        }
        val weeklyTarget = when (frequency) {
            "daily" -> 7
            "custom_days" -> scheduledDays.coerceAtLeast(1)
            else -> targetDaysPerWeek.coerceAtLeast(1)
        }
        return HabitStats(currentStreak, longest, weeklyCompleted, weeklyTarget, todayStatus)
    }

    fun logsFor(habitId: String, logs: List<Triple<String, String, String>>): List<Pair<String, String>> =
        logs.filter { it.first == habitId }.map { it.second to it.third }
}
