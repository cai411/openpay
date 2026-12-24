package app.openpay.wallet.model

import kotlinx.serialization.Serializable

@Serializable
data class CardThemeRegistry(
    val schemaVersion: Int = 1,
    val themes: List<CardThemeConfig> = emptyList(),
)

@Serializable
data class CardThemeConfig(
    val id: String,
    val name: String,
    val target: ThemeTarget,
    val priority: Int = 0,
    val style: CardThemeStyle,
    val assetPath: String? = null,
    val enabled: Boolean = true,
)

@Serializable
data class ThemeTarget(
    val type: String,
    val id: String? = null,
) {
    companion object {
        const val TYPE_ISSUER = "issuer"
        const val TYPE_SCHEME = "scheme"
        const val TYPE_FALLBACK = "fallback"
    }
}

@Serializable
data class CardThemeStyle(
    val gradient: List<String> = emptyList(),
    val glow: String = "",
    val ink: String = "light",
    val badge: String = "CARD",
    val subtitle: String = "",
)
