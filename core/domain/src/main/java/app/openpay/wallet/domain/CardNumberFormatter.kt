package app.openpay.wallet.domain

object CardNumberFormatter {
    fun digitsOnly(raw: String): String = raw.filter { it in '0'..'9' }

    fun groupDigits(raw: String, groupSize: Int = 4): String {
        val digits = digitsOnly(raw)
        if (digits.isEmpty()) return ""
        return digits.chunked(groupSize).joinToString(" ")
    }

    /** Default display never exposes more than the final four digits. */
    fun maskedPan(raw: String, visibleTail: Int = 4): String {
        val digits = digitsOnly(raw)
        if (digits.isEmpty()) return "•••• •••• •••• ••••"
        val tail = digits.takeLast(visibleTail.coerceAtMost(digits.length))
        val hiddenGroups = ((digits.length - tail.length + 3) / 4).coerceAtLeast(1)
        val mask = if (hiddenGroups == 4) "•••• •••• ••••" else List(hiddenGroups) { "••••" }.joinToString(" ")
        return if (hiddenGroups == 3) "$mask $tail" else "$mask $tail"
    }

    fun lastFour(raw: String): String = digitsOnly(raw).takeLast(4)

    fun maskedExpiry(visible: Boolean, month: Int, year: Int): String =
        if (visible) "%02d/%02d".format(month, year % 100).takeIf { month in 1..12 } ?: "••/••"
        else "••/••"
}
