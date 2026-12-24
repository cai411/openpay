package app.openpay.wallet.domain

import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardThemeRegistry
import app.openpay.wallet.model.ThemeTarget

object ConfigValidation {
    private val HEX_COLOR = Regex("^#[0-9a-fA-F]{6}$")

    fun validateCatalog(catalog: CardCatalog): List<String> {
        val errors = mutableListOf<String>()
        if (catalog.schemaVersion != 1) errors += "card_catalog.schemaVersion must be 1"
        if (catalog.catalogVersion.isBlank()) errors += "card_catalog.catalogVersion must not be blank"
        if (catalog.kinds.isEmpty()) errors += "card_catalog.kinds must not be empty"
        if (catalog.schemes.isEmpty()) errors += "card_catalog.schemes must not be empty"

        errors += duplicateIds("kind", catalog.kinds.map { it.id })
        errors += duplicateIds("scheme", catalog.schemes.map { it.id })
        errors += duplicateIds("issuer", catalog.issuers.map { it.id })
        errors += duplicateIds("binRule", catalog.binRules.map { it.id })

        catalog.kinds.forEach {
            if (it.id.isBlank()) errors += "kind id must not be blank"
            if (it.displayName.isBlank()) errors += "kind ${it.id}: displayName must not be blank"
        }

        val kindIds = catalog.kinds.map { it.id }.toSet()
        val schemeIds = catalog.schemes.map { it.id }.toSet()
        val issuerIds = catalog.issuers.map { it.id }.toSet()

        catalog.schemes.forEach { scheme ->
            if (scheme.id.isBlank() || scheme.displayName.isBlank() || scheme.badgeText.isBlank()) {
                errors += "scheme ${scheme.id}: id, displayName and badgeText must not be blank"
            }
            if (scheme.lengths.isEmpty() || scheme.lengths.any { it !in 12..19 }) {
                errors += "scheme ${scheme.id}: lengths must contain values in 12..19"
            }
            if (scheme.lengths.distinct().size != scheme.lengths.size) {
                errors += "scheme ${scheme.id}: lengths must be unique"
            }
            if (scheme.cvvLength !in 3..4) {
                errors += "scheme ${scheme.id}: cvvLength must be 3 or 4"
            }
        }
        catalog.issuers.forEach {
            if (it.id.isBlank() || it.displayName.isBlank()) {
                errors += "issuer ${it.id}: id and displayName must not be blank"
            }
        }

        catalog.binRules.forEach { rule ->
            val scheme = catalog.scheme(rule.schemeId)
            if (rule.id.isBlank()) errors += "binRule id must not be blank"
            if (scheme == null) errors += "binRule ${rule.id}: unknown schemeId ${rule.schemeId}"
            if (rule.kindId != null && rule.kindId !in kindIds) errors += "binRule ${rule.id}: unknown kindId ${rule.kindId}"
            if (rule.issuerId != null && rule.issuerId !in issuerIds) errors += "binRule ${rule.id}: unknown issuerId ${rule.issuerId}"
            if (rule.lengths.isEmpty() || rule.lengths.any { it !in 12..19 }) {
                errors += "binRule ${rule.id}: lengths must contain values in 12..19"
            }
            if (scheme != null && rule.lengths.any { it !in scheme.lengths }) {
                errors += "binRule ${rule.id}: lengths must be allowed by scheme ${scheme.id}"
            }
            if (rule.priority < 0) errors += "binRule ${rule.id}: priority must be >= 0"
            if (rule.cvvLength != null && rule.cvvLength !in 3..4) {
                errors += "binRule ${rule.id}: cvvLength must be 3 or 4 when set"
            }
            if (rule.prefixRanges.isEmpty()) errors += "binRule ${rule.id}: prefixRanges must not be empty"
            rule.prefixRanges.forEach { range ->
                val valid = range.from.length in 1..8 && range.from.length == range.to.length &&
                    range.from.all { it in '0'..'9' } && range.to.all { it in '0'..'9' } &&
                    range.from <= range.to
                if (!valid) {
                    errors += "binRule ${rule.id}: invalid prefix range '${range.from}'..'${range.to}' (equal-length decimal strings, from <= to, max 8 digits)"
                }
            }
        }
        return errors
    }

    fun validateThemes(registry: CardThemeRegistry, catalog: CardCatalog): List<String> {
        val errors = mutableListOf<String>()
        if (registry.schemaVersion != 1) errors += "card_themes.schemaVersion must be 1"
        if (registry.themes.isEmpty()) errors += "card_themes.themes must not be empty"
        errors += duplicateIds("theme", registry.themes.map { it.id })

        val issuerIds = catalog.issuers.map { it.id }.toSet()
        val schemeIds = catalog.schemes.map { it.id }.toSet()
        registry.themes.forEach { theme ->
            if (theme.id.isBlank() || theme.name.isBlank()) errors += "theme must have non-blank id and name"
            if (theme.priority < 0) errors += "theme ${theme.id}: priority must be >= 0"
            when (theme.target.type) {
                ThemeTarget.TYPE_ISSUER -> if (theme.target.id == null || theme.target.id !in issuerIds) {
                    errors += "theme ${theme.id}: issuer target must reference a known issuer"
                }
                ThemeTarget.TYPE_SCHEME -> if (theme.target.id == null || theme.target.id !in schemeIds) {
                    errors += "theme ${theme.id}: scheme target must reference a known scheme"
                }
                ThemeTarget.TYPE_FALLBACK -> if (theme.target.id != null) {
                    errors += "theme ${theme.id}: fallback target must not have an id"
                }
                else -> errors += "theme ${theme.id}: unknown target type '${theme.target.type}'"
            }
            if (theme.style.gradient.size < 2 || theme.style.gradient.any { !HEX_COLOR.matches(it) }) {
                errors += "theme ${theme.id}: gradient needs at least two #RRGGBB colors"
            }
            if (!HEX_COLOR.matches(theme.style.glow)) errors += "theme ${theme.id}: glow must be #RRGGBB"
            if (theme.style.ink !in setOf("light", "dark")) errors += "theme ${theme.id}: ink must be 'light' or 'dark'"
            if (theme.style.badge.isBlank()) errors += "theme ${theme.id}: badge must not be blank"
        }
        if (registry.themes.none { it.enabled && it.target.type == ThemeTarget.TYPE_FALLBACK }) {
            errors += "card_themes must include at least one enabled fallback theme"
        }
        return errors
    }

    private fun duplicateIds(label: String, ids: List<String>): List<String> =
        ids.groupingBy { it }.eachCount().filter { it.key.isBlank() || it.value > 1 }.keys
            .map { "$label id '$it' must be unique and non-blank" }
}
