package app.openpay.wallet.domain

import app.openpay.wallet.model.CardThemeConfig
import app.openpay.wallet.model.CardThemeStyle
import app.openpay.wallet.model.ThemeTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardThemeResolverTest {
    private val resolver = CardThemeResolver(SampleConfig.themes().themes)

    @Test
    fun customLocalImageWinsOverEverything() {
        val face = resolver.resolve(
            customFaceId = "face-123",
            hasReadableCustomFace = true,
            issuerId = "gate",
            schemeId = "visa",
        )
        assertEquals(CardFaceTier.CUSTOM_IMAGE, face.tier)
        assertEquals("face-123", face.customFaceId)
        assertNull(face.theme)
    }

    @Test
    fun issuerSpecificFaceBeatsSchemeDefaultForGate() {
        val face = resolver.resolve(null, false, issuerId = "gate", schemeId = "visa")
        assertEquals(CardFaceTier.ISSUER_THEME, face.tier)
        assertEquals("gate-virtual", face.theme?.id)
        assertEquals("Gate 虚拟卡 · 晨雾蓝", face.theme?.name)
    }

    @Test
    fun schemeDefaultsAreUsedWhenNoIssuerThemeExists() {
        val visa = resolver.resolve(null, false, issuerId = null, schemeId = "visa")
        assertEquals(CardFaceTier.SCHEME_THEME, visa.tier)
        assertEquals("visa-default", visa.theme?.id)

        val unionpay = resolver.resolve(null, false, issuerId = "unknown-issuer", schemeId = "unionpay")
        assertEquals(CardFaceTier.SCHEME_THEME, unionpay.tier)
        assertEquals("unionpay-default", unionpay.theme?.id)
    }

    @Test
    fun missingOrUnreadableCustomFaceFallsThroughToRegistry() {
        val unreadable = resolver.resolve("missing-face", false, issuerId = "gate", schemeId = "visa")
        assertEquals(CardFaceTier.ISSUER_THEME, unreadable.tier)
        val unknown = resolver.resolve(null, false, issuerId = null, schemeId = null)
        assertEquals(CardFaceTier.FALLBACK_THEME, unknown.tier)
        assertEquals("fallback", unknown.theme?.id)
    }

    @Test
    fun disabledThemeIsSkippedAndPriorityWorksWithinTheSameTier() {
        val themes = listOf(
            theme("low", ThemeTarget(ThemeTarget.TYPE_ISSUER, "gate"), priority = 5, enabled = true),
            theme("high", ThemeTarget(ThemeTarget.TYPE_ISSUER, "gate"), priority = 30, enabled = true),
            theme("disabled-higher", ThemeTarget(ThemeTarget.TYPE_ISSUER, "gate"), priority = 99, enabled = false),
            theme("fallback", ThemeTarget(ThemeTarget.TYPE_FALLBACK, null), priority = 0, enabled = true),
        )
        val face = CardThemeResolver(themes).resolve(null, false, "gate", "visa")
        assertEquals(CardFaceTier.ISSUER_THEME, face.tier)
        assertEquals("high", face.theme?.id)
    }

    private fun theme(id: String, target: ThemeTarget, priority: Int, enabled: Boolean) = CardThemeConfig(
        id = id,
        name = id,
        target = target,
        priority = priority,
        style = CardThemeStyle(gradient = listOf("#112233", "#445566"), glow = "#FFFFFF", badge = "CARD"),
        enabled = enabled,
    )
}
