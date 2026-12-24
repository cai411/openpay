package app.openpay.wallet.domain

import app.openpay.wallet.model.BinRuleConfig
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardSchemeConfig
import app.openpay.wallet.model.IssuerConfig
import app.openpay.wallet.model.PrefixRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardIdentifierTest {
    private val catalog = SampleConfig.catalog()
    private val identifier = CardIdentifier(catalog)

    @Test
    fun sampleCatalogPassesValidation() {
        assertEquals(emptyList<String>(), ConfigValidation.validateCatalog(catalog))
        assertEquals(emptyList<String>(), ConfigValidation.validateThemes(SampleConfig.themes(), catalog))
    }

    @Test
    fun recognizesSchemesFromConfiguredPrefixes() {
        val visa = identifier.identify(PanFactory.luhnValid("424242"))
        assertEquals("visa", visa.schemeId)
        assertEquals("scheme-visa", visa.matchedRuleId)
        assertEquals("credit", visa.kindId)
        assertTrue(visa.fullyValid)

        val mastercard = identifier.identify(PanFactory.luhnValid("512345"))
        assertEquals("mastercard", mastercard.schemeId)
        assertTrue(mastercard.fullyValid)

        val unionpay = identifier.identify(PanFactory.luhnValid("622202"))
        assertEquals("unionpay", unionpay.schemeId)
        assertEquals("debit", unionpay.kindId)
        assertTrue(unionpay.fullyValid)
    }

    @Test
    fun gateExampleRuleWinsOverGenericVisaRule() {
        val gatePan = PanFactory.luhnValid("489900")
        val result = identifier.identify(gatePan)
        assertEquals("sample-gate-virtual", result.matchedRuleId)
        assertEquals("gate", result.issuerId)
        assertEquals("virtual", result.kindId)
        assertEquals("visa", result.schemeId)
        assertTrue(result.sampleRule)
        assertTrue(result.fullyValid)

        // A nearby number outside the fictional range stays a generic Visa.
        val plainVisa = PanFactory.luhnValid("489899")
        assertEquals("scheme-visa", identifier.identify(plainVisa).matchedRuleId)
        assertNull(identifier.identify(plainVisa).issuerId)
    }

    @Test
    fun luhnMismatchAndPartialInputAreNotComplete() {
        val valid = PanFactory.luhnValid("424242")
        val broken = valid.dropLast(1) + ((valid.last() - '0' + 1) % 10)
        val brokenResult = identifier.identify(broken)
        assertEquals("visa", brokenResult.schemeId)
        assertFalse(brokenResult.luhnValid)
        assertFalse(brokenResult.fullyValid)

        val partial = identifier.identify("4242")
        assertTrue(partial.schemeRecognized)
        assertEquals("visa", partial.schemeId)
        assertFalse(partial.lengthValid)
    }

    @Test
    fun unknownPrefixFallsBackWithoutGuessing() {
        val result = identifier.identify("9999999999999999")
        assertFalse(result.schemeRecognized)
        assertNull(result.schemeId)
        assertNull(result.issuerId)
        assertFalse(result.fullyValid)
    }

    @Test
    fun priorityBeatsLongerPrefixAndTieUsesLongestPrefix() {
        val baseCatalog = CardCatalog(
            catalogVersion = "test",
            kinds = emptyList(),
            schemes = listOf(CardSchemeConfig("visa", "Visa", "VISA", listOf(16))),
            issuers = listOf(IssuerConfig("a", "A"), IssuerConfig("b", "B")),
            binRules = listOf(
                rule("long-low", priority = 10, issuer = "a", from = "123456", to = "123456"),
                rule("short-high", priority = 20, issuer = "b", from = "1", to = "1"),
            ),
        )
        val prioritized = CardIdentifier(baseCatalog).identify("1234560000000000")
        assertEquals("b", prioritized.issuerId)
        assertEquals("short-high", prioritized.matchedRuleId)

        val samePriority = baseCatalog.copy(
            binRules = listOf(
                rule("short", priority = 10, issuer = "a", from = "1", to = "1"),
                rule("long", priority = 10, issuer = "b", from = "123456", to = "123456"),
            ),
        )
        val longest = CardIdentifier(samePriority).identify("1234560000000000")
        assertEquals("b", longest.issuerId)
        assertEquals("long", longest.matchedRuleId)
    }

    private fun rule(id: String, priority: Int, issuer: String, from: String, to: String): BinRuleConfig =
        BinRuleConfig(
            id = id,
            priority = priority,
            schemeId = "visa",
            issuerId = issuer,
            lengths = listOf(16),
            prefixRanges = listOf(PrefixRange(from, to)),
        )
}
