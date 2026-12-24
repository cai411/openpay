package app.openpay.wallet.domain

import java.time.YearMonth

object ExpiryValidator {
    fun isValid(month: Int, year: Int, now: YearMonth = YearMonth.now()): Boolean {
        if (month !in 1..12 || year !in 2000..2099) return false
        val expiry = YearMonth.of(year, month)
        return !expiry.isBefore(now)
    }

    /** Converts a two-digit year to 20xx; four-digit input is kept. Returns null when invalid. */
    fun normalizeYear(raw: String): Int? = when (raw.length) {
        2 -> raw.toIntOrNull()?.let { 2000 + it }
        4 -> raw.toIntOrNull()
        else -> null
    }
}
