package app.openpay.wallet.data.network

import app.openpay.wallet.domain.usecase.IssuerArtSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches public issuer card art from `{baseUrl}/{issuerId}` over HTTPS. Only the public,
 * catalog identifier is sent; no PAN fragment or user data is included. Redirects, non-image
 * responses, oversized payloads and unknown magic bytes are rejected.
 */
class HttpIssuerArtSource(
    private val baseUrl: String,
    private val client: OkHttpClient,
) : IssuerArtSource {
    override suspend fun fetch(issuerId: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!ISSUER_ID.matches(issuerId)) return@withContext null
        val base = baseUrl.trim().toHttpUrlOrNull() ?: return@withContext null
        if (base.scheme != "https" || base.username.isNotEmpty() || base.password.isNotEmpty()) {
            return@withContext null
        }
        val target = base.newBuilder().addPathSegment(issuerId).build()
        val request = Request.Builder()
            .url(target)
            .get()
            .header("Accept", "image/png,image/jpeg,image/webp")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val contentType = body.contentType()?.toString()?.lowercase() ?: return@use null
                if (!contentType.startsWith("image/")) return@use null
                val bytes = body.readLimited(ART_MAX_BYTES) ?: return@use null
                if (!looksLikeSupportedImage(bytes)) return@use null
                bytes
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }
    }

    private fun looksLikeSupportedImage(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val png = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        val webp = bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "RIFF" &&
            bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII) == "WEBP"
        return png || jpeg || webp
    }

    private companion object {
        val ISSUER_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
