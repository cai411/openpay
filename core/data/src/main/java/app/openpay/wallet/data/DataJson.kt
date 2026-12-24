package app.openpay.wallet.data

import kotlinx.serialization.json.Json

object DataJson {
    val default: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
}
