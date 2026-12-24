package app.openpay.wallet.domain

import app.openpay.wallet.model.CardThemeConfig
import app.openpay.wallet.model.ThemeTarget

enum class CardFaceTier { CUSTOM_IMAGE, ISSUER_THEME, SCHEME_THEME, FALLBACK_THEME }

data class ResolvedCardFace(
    val tier: CardFaceTier,
    val customFaceId: String? = null,
    val theme: CardThemeConfig? = null,
)

/**
 * Resolves the face using the configured registry in this exact order:
 * local custom image > issuer-specific theme > scheme default theme > fallback theme.
 */
class CardThemeResolver(private val themes: List<CardThemeConfig>) {

    fun resolve(
        customFaceId: String?,
        hasReadableCustomFace: Boolean,
        issuerId: String?,
        schemeId: String?,
    ): ResolvedCardFace {
        if (hasReadableCustomFace && !customFaceId.isNullOrBlank()) {
            return ResolvedCardFace(CardFaceTier.CUSTOM_IMAGE, customFaceId = customFaceId)
        }
        pick(ThemeTarget.TYPE_ISSUER, issuerId)?.let {
            return ResolvedCardFace(CardFaceTier.ISSUER_THEME, theme = it)
        }
        pick(ThemeTarget.TYPE_SCHEME, schemeId)?.let {
            return ResolvedCardFace(CardFaceTier.SCHEME_THEME, theme = it)
        }
        val fallback = pick(ThemeTarget.TYPE_FALLBACK, null)
            ?: error("Theme registry has no enabled fallback theme")
        return ResolvedCardFace(CardFaceTier.FALLBACK_THEME, theme = fallback)
    }

    private fun pick(type: String, id: String?): CardThemeConfig? {
        if (type != ThemeTarget.TYPE_FALLBACK && id.isNullOrBlank()) return null
        return themes
            .asSequence()
            .filter { it.enabled && it.target.type == type && it.target.id == id }
            .sortedWith(compareByDescending<CardThemeConfig> { it.priority }.thenBy { it.id })
            .firstOrNull()
    }
}
