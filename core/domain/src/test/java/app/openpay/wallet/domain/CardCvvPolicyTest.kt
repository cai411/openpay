package app.openpay.wallet.domain

import app.openpay.wallet.model.BinRuleConfig
import app.openpay.wallet.model.CardSchemeConfig
import app.openpay.wallet.model.PrefixRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardCvvPolicyTest {
    private val catalog = SampleConfig.catalog()

    @Test
    fun catalogDrivesThreeDigitCvvForVisaMastercardAndUnionPay() {
        val identifier = CardIdentifier(catalog)
        assertEquals(3, identifier.identify(PanFactory.luhnValid("424242")).cvvLength)
        assertEquals(3, identifier.identify(PanFactory.luhnValid("512345")).cvvLength)
        assertEquals(3, identifier.identify(PanFactory.luhnValid("622202")).cvvLength)
        // The Gate virtual card is a Visa sample and must inherit the Visa CVV length.
        assertEquals(3, identifier.identify(PanFactory.luhnValid("489900")).cvvLength)
    }

    @Test
    fun amexUsesFourDigitCidFromJsonConfig() {
        val identifier = CardIdentifier(catalog)
        val amex = identifier.identify(PanFactory.luhnValid("34", length = 15))
        assertEquals("amex", amex.schemeId)
        assertEquals("scheme-amex", amex.matchedRuleId)
        assertEquals(15, identifier.normalized(PanFactory.luhnValid("37", length = 15)).length)
        assertEquals("amex", identifier.identify(PanFactory.luhnValid("37", length = 15)).schemeId)
        assertEquals(4, amex.cvvLength)
        assertTrue(amex.fullyValid)
        assertNull(identifier.identify("999999").cvvLength)
    }

    @Test
    fun binRuleCanOverrideSchemeCvvLength() {
        val withOverride = catalog.copy(
            binRules = catalog.binRules + BinRuleConfig(
                id = "override-sample",
                priority = 200,
                schemeId = "visa",
                lengths = listOf(16),
                prefixRanges = listOf(PrefixRange("489900", "489999")),
                cvvLength = 4,
                sample = true,
            ),
        )
        assertEquals(emptyList<String>(), ConfigValidation.validateCatalog(withOverride))
        val identifier = CardIdentifier(withOverride)
        assertEquals(4, identifier.identify(PanFactory.luhnValid("489900")).cvvLength)
        assertEquals(3, identifier.identify(PanFactory.luhnValid("424242")).cvvLength)
    }

    @Test
    fun olderJsonWithoutCvvLengthDefaultsToThreeDigits() {
        val scheme = CardSchemeConfig("visa", "Visa", "VISA", listOf(16))
        assertEquals(3, scheme.cvvLength)
        val base = catalog.copy(
            schemes = listOf(scheme),
            issuers = emptyList(),
            binRules = listOf(catalog.binRules.first { it.id == "scheme-visa" }.copy(cvvLength = null)),
        )
        assertEquals(3, CardIdentifier(base).identify(PanFactory.luhnValid("424242")).cvvLength)
    }

    @Test
    fun invalidCvvLengthsAreRejectedByConfigValidation() {
        val badScheme = catalog.copy(
            schemes = catalog.schemes.map { if (it.id == "visa") it.copy(cvvLength = 2) else it },
        )
        assertTrue(
            ConfigValidation.validateCatalog(badScheme).any { it == "scheme visa: cvvLength must be 3 or 4" },
        )
        val badRule = catalog.copy(
            binRules = catalog.binRules.map { if (it.id == "scheme-visa") it.copy(cvvLength = 5) else it },
        )
        assertTrue(
            ConfigValidation.validateCatalog(badRule)
                .any { it == "binRule scheme-visa: cvvLength must be 3 or 4 when set" },
        )
    }
}
