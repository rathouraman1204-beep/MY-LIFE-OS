package life.os.mobile.core.common

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object Money {
    fun parseToMinor(input: String): Long {
        val cleaned = input.replace(Regex("[,\\s₹$€£¥]"), "").trim()
        if (cleaned.isEmpty()) return 0
        val major = cleaned.toDoubleOrNull() ?: return 0
        return (major * 100.0).roundToLong()
    }

    fun format(minor: Long, currency: String = "INR"): String {
        val locale = when (currency.uppercase()) {
            "USD" -> Locale.US
            "EUR" -> Locale.GERMANY
            "GBP" -> Locale.UK
            "JPY" -> Locale.JAPAN
            else -> Locale("en", "IN")
        }
        val format = NumberFormat.getCurrencyInstance(locale)
        runCatching { format.currency = Currency.getInstance(currency.uppercase()) }
        val major = abs(minor) / 100.0
        format.minimumFractionDigits = if (minor % 100L == 0L) 0 else 2
        format.maximumFractionDigits = 2
        val formatted = format.format(major)
        return if (minor < 0) "-$formatted" else formatted
    }
}
