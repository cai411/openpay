package app.openpay.wallet.domain

object LuhnValidator {
    fun isValid(digits: String): Boolean {
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return false
        var sum = 0
        var doubleDigit = false
        for (index in digits.lastIndex downTo 0) {
            var value = digits[index] - '0'
            if (doubleDigit) {
                value *= 2
                if (value > 9) value -= 9
            }
            sum += value
            doubleDigit = !doubleDigit
        }
        return sum % 10 == 0
    }
}
