package app.openpay.wallet.domain

import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardThemeRegistry
import kotlinx.serialization.json.Json
import java.io.File

internal object SampleConfig {
    private val json = Json { ignoreUnknownKeys = true }

    fun readText(path: String): String {
        val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream(path)
            ?: File("../model/src/main/resources/$path").takeIf { it.isFile }?.inputStream()
            ?: error("Missing test resource $path")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun catalog(): CardCatalog = json.decodeFromString<CardCatalog>(readText("config/card_catalog.json"))

    fun themes(): CardThemeRegistry = json.decodeFromString<CardThemeRegistry>(readText("config/card_themes.json"))
}

internal object PanFactory {
    fun luhnValid(prefix: String, length: Int = 16): String {
        require(length > prefix.length)
        val partial = prefix + "0".repeat(length - prefix.length - 1)
        for (digit in '0'..'9') {
            val candidate = partial + digit
            if (LuhnValidator.isValid(candidate)) return candidate
        }
        error("Unable to complete Luhn number for $prefix")
    }
}
