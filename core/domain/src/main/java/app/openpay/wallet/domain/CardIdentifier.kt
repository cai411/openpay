package app.openpay.wallet.domain

import app.openpay.wallet.model.BinRuleConfig
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.PrefixRange

data class CardIdentification(
    val schemeId: String? = null,
    val kindId: String? = null,
    val issuerId: String? = null,
    val matchedRuleId: String? = null,
    val luhnValid: Boolean = false,
    val lengthValid: Boolean = false,
    val sampleRule: Boolean = false,
    val cvvLength: Int? = null,
) {
    val schemeRecognized: Boolean get() = matchedRuleId != null
    val fullyValid: Boolean
        get() = schemeRecognized && lengthValid && luhnValid
}

/**
 * Pure, deterministic local BIN matcher driven exclusively by the JSON catalog.
 * Partial prefixes are supported so the add form can preview a card while the user types.
 */
class CardIdentifier(private val catalog: CardCatalog) {

    fun identify(raw: String): CardIdentification {
        val digits = CardNumberFormatter.digitsOnly(raw)
        if (digits.isEmpty()) return CardIdentification()

        var bestRule: BinRuleConfig? = null
        var bestPrefixLength = -1

        for (rule in catalog.binRules) {
            val scheme = catalog.scheme(rule.schemeId) ?: continue
            val maxLength = rule.lengths.maxOrNull() ?: scheme.lengths.maxOrNull() ?: continue
            if (digits.length > maxLength) continue
            val matchedPrefix = rule.prefixRanges
                .filter { prefixRangeMatches(digits, it) }
                .maxOfOrNull { it.from.length }
                ?: continue

            val current = bestRule
            val wins = current == null ||
                rule.priority > current.priority ||
                (rule.priority == current.priority && matchedPrefix > bestPrefixLength) ||
                (rule.priority == current.priority && matchedPrefix == bestPrefixLength && rule.id < current.id)
            if (wins) {
                bestRule = rule
                bestPrefixLength = matchedPrefix
            }
        }

        val rule = bestRule
        val scheme = rule?.let { catalog.scheme(it.schemeId) }
        val luhnValid = LuhnValidator.isValid(digits)
        val lengthValid = rule != null && digits.length in rule.lengths
        return CardIdentification(
            schemeId = rule?.schemeId,
            kindId = rule?.kindId,
            issuerId = rule?.issuerId,
            matchedRuleId = rule?.id,
            luhnValid = luhnValid,
            lengthValid = lengthValid,
            sampleRule = rule?.sample ?: false,
            cvvLength = rule?.cvvLength ?: scheme?.cvvLength,
        )
    }

    fun normalized(raw: String): String = CardNumberFormatter.digitsOnly(raw)

    fun networkPrefix(raw: String): String = CardNumberFormatter.digitsOnly(raw).take(8)

    private fun prefixRangeMatches(digits: String, range: PrefixRange): Boolean {
        val from = range.from
        val to = range.to
        if (from.isEmpty() || from.length != to.length) return false
        val compared = minOf(digits.length, from.length)
        if (compared == 0) return false
        val head = digits.take(compared)
        return head >= from.take(compared) && head <= to.take(compared)
    }
}
