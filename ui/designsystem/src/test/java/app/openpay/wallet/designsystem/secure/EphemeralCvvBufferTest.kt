package app.openpay.wallet.designsystem.secure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EphemeralCvvBufferTest {
    @Test
    fun acceptsOnlyDigitsUpToCapacity() {
        val buffer = EphemeralCvvBuffer(4)
        assertTrue(buffer.append(1))
        assertTrue(buffer.append(2))
        assertTrue(buffer.append(3))
        assertTrue(buffer.append(4))
        assertTrue(buffer.isComplete)
        assertEquals(4, buffer.length)
        assertFalse("must not accept a fifth digit", buffer.append(5))
        assertFalse("must reject negative digits", buffer.append(-1))
        assertFalse("must reject digits above nine", buffer.append(10))
        assertEquals(listOf(1, 2, 3, 4), (0..3).map { buffer.digitAt(it) })
        assertNull(buffer.digitAt(4))
        assertNull(buffer.digitAt(-1))

        val threeDigit = EphemeralCvvBuffer(3)
        repeat(3) { assertTrue(threeDigit.append(7)) }
        assertTrue(threeDigit.isComplete)
        assertFalse(threeDigit.append(8))
    }

    @Test
    fun backspaceOverwritesSlotAndRejectsEmptyBackspace() {
        val buffer = EphemeralCvvBuffer(4)
        assertFalse(buffer.backspace())
        buffer.append(9)
        buffer.append(8)
        assertTrue(buffer.backspace())
        assertEquals(1, buffer.length)
        assertNull(buffer.digitAt(1))
        assertFalse(buffer.isComplete)
        assertTrue(buffer.backspace())
        assertEquals(0, buffer.length)
        assertFalse(buffer.backspace())
        assertTrue(buffer.append(3))
        assertEquals(3, buffer.digitAt(0))
        assertFalse(buffer.isComplete)
    }

    @Test
    fun clearOverwritesEverySlotAndResetsLogicalLength() {
        val buffer = EphemeralCvvBuffer(4)
        buffer.append(1)
        buffer.append(2)
        buffer.clear()
        assertEquals(0, buffer.length)
        assertFalse(buffer.isComplete)
        for (index in 0..4) assertNull(buffer.digitAt(index))
        assertTrue(buffer.append(9))
        assertTrue(buffer.append(9))
        assertTrue(buffer.append(9))
        assertTrue(buffer.append(9))
        assertEquals(4, buffer.length)
    }

    @Test
    fun toStringNeverRevealsDigits() {
        val buffer = EphemeralCvvBuffer(3)
        buffer.append(7)
        buffer.append(4)
        buffer.append(6)
        val text = buffer.toString()
        assertTrue(text.contains("redacted"))
        assertFalse(text.contains("746"))
        assertFalse(text.contains("7"))
        assertEquals("EphemeralCvvBuffer(redacted, length=3)", text)
    }

    @Test
    fun capacityOutsideThreeToFourIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { EphemeralCvvBuffer(2) }
        assertThrows(IllegalArgumentException::class.java) { EphemeralCvvBuffer(5) }
    }
}
