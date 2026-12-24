package app.openpay.wallet.domain

import app.openpay.wallet.model.CardDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class CardValidatorTest {
    private val catalog = SampleConfig.catalog()
    private val now = YearMonth.of(2030, 6)

    @Test
    fun luhnImplementationAcceptsKnownNumbersAndRejectsTypo() {
        assertTrue(LuhnValidator.isValid("4242424242424242"))
        assertTrue(LuhnValidator.isValid("5555555555554444"))
        assertTrue(LuhnValidator.isValid("378282246310005"))
        assertFalse(LuhnValidator.isValid("4242424242424241"))
        assertFalse(LuhnValidator.isValid(""))
        assertFalse(LuhnValidator.isValid("4242 4242 4242 4242"))
    }

    @Test
    fun validDraftPassesValidation() {
        val draft = CardDraft(
            pan = PanFactory.luhnValid("424242"),
            expiryMonth = "12",
            expiryYear = "30",
            holderName = "JOHN DOE",
            label = "日常",
            notes = "测试备注",
        )
        assertTrue(CardValidator.validate(draft, catalog, now).isValid)
    }

    @Test
    fun invalidPanLengthLuhnAndExpiryAreReported() {
        val badLuhn = CardValidator.validate(
            CardDraft(pan = "4242424242424241", expiryMonth = "12", expiryYear = "30"),
            catalog,
            now,
        )
        assertNotNull(badLuhn.error(CardField.PAN))

        val unknown = CardValidator.validate(
            CardDraft(pan = "9999999999999999", expiryMonth = "12", expiryYear = "30"),
            catalog,
            now,
        )
        assertNotNull(unknown.error(CardField.PAN))
        assertTrue(unknown.error(CardField.EXPIRY) == null)

        val expired = CardValidator.validate(
            CardDraft(pan = PanFactory.luhnValid("424242"), expiryMonth = "05", expiryYear = "30"),
            catalog,
            now,
        )
        assertNotNull(expired.error(CardField.EXPIRY))

        val badMonth = CardValidator.validate(
            CardDraft(pan = PanFactory.luhnValid("424242"), expiryMonth = "13", expiryYear = "31"),
            catalog,
            now,
        )
        assertNotNull(badMonth.error(CardField.EXPIRY))
    }

    @Test
    fun textFieldLimitsAreEnforcedByValidator() {
        val draft = CardDraft(
            pan = PanFactory.luhnValid("622202"),
            expiryMonth = "01",
            expiryYear = "31",
            holderName = "A".repeat(CardValidator.MAX_HOLDER_LENGTH + 1),
            label = "L".repeat(CardValidator.MAX_LABEL_LENGTH + 1),
            notes = "N".repeat(CardValidator.MAX_NOTES_LENGTH + 1),
        )
        val result = CardValidator.validate(draft, catalog, now)
        assertNotNull(result.error(CardField.HOLDER))
        assertNotNull(result.error(CardField.LABEL))
        assertNotNull(result.error(CardField.NOTES))
        assertEquals(3, result.errors.size)
    }

    @Test
    fun expiryYearNormalizationAndCurrentMonthBoundary() {
        assertEquals(2030, ExpiryValidator.normalizeYear("30"))
        assertEquals(2030, ExpiryValidator.normalizeYear("2030"))
        assertNull(ExpiryValidator.normalizeYear("3"))
        assertFalse(ExpiryValidator.isValid(5, 2030, YearMonth.of(2030, 6)))
        assertTrue(ExpiryValidator.isValid(6, 2030, YearMonth.of(2030, 6)))
        assertTrue(ExpiryValidator.isValid(12, 2030, YearMonth.of(2030, 1)))
    }
}
