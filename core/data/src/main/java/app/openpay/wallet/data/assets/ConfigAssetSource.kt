package app.openpay.wallet.data.assets

import android.content.res.AssetManager
import app.openpay.wallet.data.DataJson
import app.openpay.wallet.domain.ConfigValidation
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardThemeRegistry
import kotlinx.serialization.json.Json

/**
 * Reads the single-source-of-truth JSON from assets. Invalid configuration fails loudly with
 * field-level messages instead of silently drawing a wrong face or applying a wrong rule.
 */
class ConfigAssetSource(
    private val assets: AssetManager,
    private val json: Json = DataJson.default,
) {
    fun loadCatalog(): CardCatalog {
        val raw = read(CATALOG_PATH)
        val catalog = try {
            json.decodeFromString<CardCatalog>(raw)
        } catch (error: Exception) {
            throw IllegalArgumentException("card_catalog.json 解析失败: ${error.message}", error)
        }
        val errors = ConfigValidation.validateCatalog(catalog)
        if (errors.isNotEmpty()) throw IllegalArgumentException("card_catalog.json 校验失败: " + errors.joinToString("; "))
        return catalog
    }

    fun loadThemes(catalog: CardCatalog): CardThemeRegistry {
        val raw = read(THEMES_PATH)
        val registry = try {
            json.decodeFromString<CardThemeRegistry>(raw)
        } catch (error: Exception) {
            throw IllegalArgumentException("card_themes.json 解析失败: ${error.message}", error)
        }
        val errors = ConfigValidation.validateThemes(registry, catalog)
        if (errors.isNotEmpty()) throw IllegalArgumentException("card_themes.json 校验失败: " + errors.joinToString("; "))
        return registry
    }

    private fun read(path: String): String =
        assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

    companion object {
        const val CATALOG_PATH = "config/card_catalog.json"
        const val THEMES_PATH = "config/card_themes.json"
    }
}
