package app.openpay.wallet.data.network

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpIssuerArtSourceTest {
    private val png = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 1, 2, 3, 4,
    )

    @Test
    fun fetchUsesPublicCatalogIdentifierAndAcceptsPng() = runBlocking {
        val interceptor = CapturingInterceptor { request -> bytesResponse(request, png) }
        val source = HttpIssuerArtSource("https://art.example.test/assets/", client(interceptor))

        val result = source.fetch("gate")

        assertNotNull(result)
        assertArrayEquals(png, result)
        assertEquals(1, interceptor.requestCount)
        val request = interceptor.lastRequest!!
        assertEquals("GET", request.method)
        assertEquals("https://art.example.test/assets/gate", request.url.toString())
        assertNull(request.body)
        assertTrue(request.header("Accept")!!.contains("image/png"))
    }

    @Test
    fun invalidIssuerIdOrUnsafeBaseUrlNeverIssuesRequest() = runBlocking {
        val interceptor = CapturingInterceptor { request -> bytesResponse(request, png) }
        val source = HttpIssuerArtSource(BASE_URL, client(interceptor))
        for (bad in listOf("", "../gate", "gate/other", "gate?x=1", "gate#fragment", ".hidden", "a".repeat(65))) {
            assertNull("should reject '$bad'", source.fetch(bad))
        }
        assertEquals(0, interceptor.requestCount)

        assertNull(HttpIssuerArtSource("http://art.example.test/assets", client(interceptor)).fetch("gate"))
        assertNull(HttpIssuerArtSource("https://user:secret@art.example.test/assets", client(interceptor)).fetch("gate"))
        assertNull(HttpIssuerArtSource("not a url", client(interceptor)).fetch("gate"))
        assertEquals(0, interceptor.requestCount)
    }

    @Test
    fun errorNonImageOrWrongMagicReturnsNull() {
        assertNull(fetchWith(bytes = png, code = 404))
        assertNull(fetchWith(bytes = png, mediaType = "text/plain"))
        assertNull(fetchWith(bytes = "hello world!!".toByteArray(), mediaType = "image/png"))
        assertNull(fetchWith(bytes = ByteArray(12)))
        assertNull(fetchWith(bytes = png, code = 500))
    }

    @Test
    fun oversizedImageBodyIsRejected() {
        val huge = ByteArray(ART_MAX_BYTES + 1).also { png.copyInto(it) }
        assertNull(fetchWith(bytes = huge))
        assertEquals(ART_MAX_BYTES + 1, huge.size)
    }

    @Test
    fun jpegAndWebpMagicAreAccepted() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + ByteArray(16)
        val webp = "RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray() + ByteArray(8)
        val jpegResult = fetchWith(bytes = jpeg, mediaType = "image/jpeg")
        val webpResult = fetchWith(bytes = webp, mediaType = "image/webp")
        assertNotNull(jpegResult)
        assertArrayEquals(jpeg, jpegResult)
        assertNotNull(webpResult)
        assertArrayEquals(webp, webpResult)
    }

    private fun fetchWith(
        bytes: ByteArray,
        code: Int = 200,
        mediaType: String = "image/png",
    ): ByteArray? {
        val interceptor = CapturingInterceptor { request -> bytesResponse(request, bytes, code, mediaType) }
        return runBlocking { HttpIssuerArtSource(BASE_URL, client(interceptor)).fetch("gate") }
    }

    private class CapturingInterceptor(
        private val responder: (Request) -> Response,
    ) : Interceptor {
        var requestCount: Int = 0
            private set
        var lastRequest: Request? = null
            private set

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requestCount++
            lastRequest = request
            return responder(request)
        }
    }

    private companion object {
        const val BASE_URL = "https://art.example.test/assets"

        fun client(interceptor: Interceptor): OkHttpClient =
            OkHttpClient.Builder().addInterceptor(interceptor).build()

        fun bytesResponse(
            request: Request,
            bytes: ByteArray,
            code: Int = 200,
            mediaType: String = "image/png",
        ): Response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test")
            .body(bytes.toResponseBody(mediaType.toMediaType()))
            .build()
    }
}
