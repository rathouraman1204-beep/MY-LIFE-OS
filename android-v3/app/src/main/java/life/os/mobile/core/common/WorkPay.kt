package life.os.mobile.core.common

import life.os.mobile.core.database.WorkDayEntity
import org.json.JSONObject
import kotlin.math.roundToLong

data class PayRule(
    val basis: String,
    val rateMinor: Long,
    val paidDaysInMonth: Int,
    val paidLeaveMinutes: Int,
    val paymentDay: Int = 1,
)

object WorkPay {
    fun parse(raw: String?): PayRule? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(raw)
            PayRule(
                basis = json.optString("basis", "monthly"),
                rateMinor = json.optLong("rateMinor", 0),
                paidDaysInMonth = json.optInt("paidDaysInMonth", 30).coerceAtLeast(1),
                paidLeaveMinutes = json.optInt("paidLeaveMinutes", 480),
                paymentDay = json.optInt("paymentDay", 1).coerceIn(1, 31),
            )
        }.getOrNull()?.takeIf { it.rateMinor > 0 }
    }

    fun encode(rule: PayRule): String = JSONObject()
        .put("basis", rule.basis)
        .put("rateMinor", rule.rateMinor)
        .put("paidDaysInMonth", rule.paidDaysInMonth)
        .put("paidLeaveMinutes", rule.paidLeaveMinutes)
        .put("paymentDay", rule.paymentDay.coerceIn(1, 31))
        .toString()

    fun workedMinutes(day: WorkDayEntity): Int? {
        val start = day.startTime ?: return null
        val end = day.endTime ?: return null
        val duration = (PlannerMath.timeToMinutes(end) - PlannerMath.timeToMinutes(start) + 1440) % 1440
        return if (duration > day.breakMinutes) duration - day.breakMinutes else null
    }

    fun estimate(day: WorkDayEntity, rule: PayRule?): Long? {
        if (day.status == "leave" || day.status == "day_off" || day.status == "unpaid_leave") return 0
        if (rule == null) return null
        if (rule.basis == "hourly") {
            val minutes = if (day.status == "paid_leave") rule.paidLeaveMinutes * day.units else workedMinutes(day)?.toDouble()
            return minutes?.let { (rule.rateMinor * (it / 60.0)).roundToLong() }
        }
        val divisor = if (rule.basis == "monthly") rule.paidDaysInMonth else 1
        return (rule.rateMinor * (day.units / divisor)).roundToLong()
    }
}
