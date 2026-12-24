package app.openpay.wallet.model

import kotlinx.serialization.Serializable

/**
 * JSON-driven card catalog. Rule prefix ranges are inclusive decimal digit strings of equal
 * length; the most specific configuration is chosen by [BinRuleConfig.priority] first and then
 * by the longest matched prefix.
 */
@Serializable
data class CardCatalog(
    val schemaVersion: Int = 1,
    val catalogVersion: String = "",
    val kinds: List<CardKindConfig> = emptyList(),
    val schemes: List<CardSchemeConfig> = emptyList(),
    val issuers: List<IssuerConfig> = emptyList(),
    val binRules: List<BinRuleConfig> = emptyList(),
) {
    fun kind(id: String?): CardKindConfig? = kinds.firstOrNull { it.id == id }
    fun scheme(id: String?): CardSchemeConfig? = schemes.firstOrNull { it.id == id }
    fun issuer(id: String?): IssuerConfig? = issuers.firstOrNull { it.id == id }
}

@Serializable
data class CardKindConfig(
    val id: String,
    val displayName: String,
    val order: Int = 0,
)

@Serializable
data class CardSchemeConfig(
    val id: String,
    val displayName: String,
    val badgeText: String,
    val lengths: List<Int> = emptyList(),
    val luhnRequired: Boolean = true,
    /** Number of security-code digits printed on the card (3 for CVV2/CVC2, 4 for Amex CID). */
    val cvvLength: Int = 3,
)

@Serializable
data class IssuerConfig(
    val id: String,
    val displayName: String,
    val aliases: List<String> = emptyList(),
    val notes: String? = null,
)

@Serializable
data class PrefixRange(
    val from: String,
    val to: String,
)

@Serializable
data class BinRuleConfig(
    val id: String,
    val priority: Int = 0,
    val schemeId: String,
    val kindId: String? = null,
    val issuerId: String? = null,
    val lengths: List<Int> = emptyList(),
    val prefixRanges: List<PrefixRange> = emptyList(),
    /** True only for illustrative BIN ranges that must not be mistaken for real-world data. */
    val sample: Boolean = false,
    /** Optional issuer/rule override of the scheme's CVV length; null inherits the scheme. */
    val cvvLength: Int? = null,
)
