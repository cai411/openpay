package app.openpay.wallet.designsystem.secure

/**
 * Short-lived, fixed-capacity CVV buffer. It intentionally is not serializable, exposes no
 * String conversion, and never leaves this UI module. [toString] is redacted so accidental
 * logging or exception interpolation cannot reveal digits.
 */
class EphemeralCvvBuffer(private val capacity: Int = 4) {
    init {
        require(capacity in 3..4) { "CVV capacity must be 3 or 4 digits" }
    }

    private val storage = CharArray(capacity)
    var length: Int = 0
        private set

    val isComplete: Boolean get() = length == capacity

    fun append(digit: Int): Boolean {
        if (digit !in 0..9 || length >= capacity) return false
        storage[length] = ('0'.code + digit).toChar()
        length++
        return true
    }

    fun backspace(): Boolean {
        if (length == 0) return false
        length--
        storage[length] = '0'
        return true
    }

    /** Overwrites every cell, not just the logical length. */
    fun clear() {
        storage.fill('0')
        length = 0
    }

    fun digitAt(index: Int): Int? =
        if (index in 0 until length) storage[index] - '0' else null

    override fun toString(): String = "EphemeralCvvBuffer(redacted, length=$length)"
}
