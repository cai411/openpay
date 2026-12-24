package app.openpay.wallet.data.network

import app.openpay.wallet.domain.usecase.BinLookupResult
import app.openpay.wallet.domain.usecase.BinLookupSource
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import java.util.concurrent.TimeUnit

/** Shared hardened client: HTTPS only at call sites, no redirects, short timeouts, no retries. */
object WalletHttp {
    fun createClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()
}

/**
 * Reads at most [maxBytes] without trusting Content-Length. Callers must close the response.
 */
internal fun ResponseBody.readLimited(maxBytes: Int): ByteArray? {
    if (contentLength() > maxBytes) return null
    val buffer = ByteArray(maxBytes + 1)
    var offset = 0
    val stream = byteStream()
    while (offset < buffer.size) {
        val read = stream.read(buffer, offset, buffer.size - offset)
        if (read < 0) break
        offset += read
    }
    if (offset > maxBytes) return null
    return buffer.copyOf(offset)
}

internal const val JSON_MAX_BYTES = 8 * 1024
internal const val ART_MAX_BYTES = 512 * 1024
