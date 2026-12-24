package app.openpay.wallet.data.network

import app.openpay.wallet.data.DataJson
import app.openpay.wallet.domain.usecase.BinLookupResult
import app.openpay.wallet.domain.usecase.BinLookupSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The only request body is a JSON object containing a 6-8 digit BIN prefix. The source returns
 * null on any failure (HTTP error, timeout, malformed payload, unsafe endpoint) so callers keep
 * the local identification result.
 */
class HttpBinLookupSource(
    private val endpoint: String,
    private val client: OkHttpClient,
    private val json: Json = DataJson.default,
) : BinLookupSource {
    override suspend fun lookup(binPrefix: String): BinLookupResult? = withContext(Dispatchers.IO) {
        val url = endpoint.toHttpUrlOrNull() ?: return@withContext null
        if (url.scheme != "https" || url.username.isNotEmpty() || url.password.isNotEmpty()) {
            return@withContext null
        }
        val bin = binPrefix.filter { it in '0'..'9' }
        if (!BIN_PATTERN.matches(bin)) return@withContext null
        try {
            val payload = json.encodeToString(BinLookupRequest(bin = bin))
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(url)
                .post(payload)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val bytes = body.readLimited(JSON_MAX_BYTES) ?: return@use null
                val decoded = json.decodeFromString<BinLookupResponse>(bytes.toString(Charsets.UTF_8))
                BinLookupResult(
                    schemeId = decoded.schemeId?.takeIf { it.isNotBlank() },
                    kindId = decoded.kindId?.takeIf { it.isNotBlank() },
                    issuerId = decoded.issuerId?.takeIf { it.isNotBlank() },
                    issuerName = decoded.issuerName?.takeIf { it.isNotBlank() },
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }
    }

    private companion object {
        val BIN_PATTERN = Regex("^[0-9]{6,8}$")
    }
}

@Serializable
data class BinLookupRequest(val bin: String)

@Serializable
data class BinLookupResponse(
    val schemeId: String? = null,
    val kindId: String? = null,
    val issuerId: String? = null,
    val issuerName: String? = null,
)
