package app.openpay.wallet.data.network

import app.openpay.wallet.domain.usecase.BinLookupResult
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HttpBinLookupSourceTest {
    @Test
    fun validLookupSendsOnlyEightDigitBinAndParsesResponse() = runBlocking {
        val interceptor = CapturingInterceptor { request ->
            jsonResponse(
                request,
                """{"schemeId":"visa","kindId":"virtual","issuerId":"gate","issuerName":"Gate 虚拟卡","ignored":"x"}""",
            )
        }
        val source = HttpBinLookupSource(ENDPOINT, client(interceptor))

        val result = source.lookup("48990012")

        assertEquals(BinLookupResult("visa", "virtual", "gate", "Gate 虚拟卡"), result)
        assertEquals(1, interceptor.requestCount)
        val request = interceptor.lastRequest!!
        assertEquals("POST", request.method)
        assertEquals("bin.example.test", request.url.host)
        assertEquals("/lookup", request.url.encodedPath)
        assertEquals("""{"bin":"48990012"}""", interceptor.lastRequestBody)
        assertEquals("application/json", request.header("Accept"))
        assertFalse(interceptor.lastRequestBody!!.contains("4899001234567890"))
        assertFalse(request.url.toString().contains("48990012"))
    }

    @Test
    fun invalidBinOrUnsafeEndpointReturnsNullWithoutAnyRequest() = runBlocking {
        val interceptor = CapturingInterceptor { request -> jsonResponse(request, """{"schemeId":"visa"}""") }
        val source = HttpBinLookupSource(ENDPOINT, client(interceptor))

        for (bad in listOf("", "12345", "123456789", "4242424242424242", "abcdefgh", "48990012-3456")) {
            assertNull("should reject '$bad'", source.lookup(bad))
        }
        assertEquals("invalid BINs must never reach the network layer", 0, interceptor.requestCount)

        assertNull(HttpBinLookupSource("http://bin.example.test/lookup", client(interceptor)).lookup("48990012"))
        assertNull(HttpBinLookupSource("https://user:secret@bin.example.test/lookup", client(interceptor)).lookup("48990012"))
        assertNull(HttpBinLookupSource("not a url", client(interceptor)).lookup("48990012"))
        assertEquals(0, interceptor.requestCount)
    }

    @Test
    fun nonHttpsServerErrorMalformedOrOversizedResponseFallsBackToNull() {
        val oversized = """{"issuerName":"""" + "x".repeat(9_000) + """"}"""
        val cases = listOf(
            Triple(500, """{"schemeId":"visa"}""", "application/json"),
            Triple(200, "not-json", "application/json"),
            Triple(200, "[]", "application/json"),
            Triple(200, """{"schemeId":123}""", "application/json"),
            Triple(200, oversized, "application/json"),
        )
        for ((code, body, mediaType) in cases) {
            val interceptor = CapturingInterceptor { request -> jsonResponse(request, body, code, mediaType) }
            val result = runBlocking { HttpBinLookupSource(ENDPOINT, client(interceptor)).lookup("48990012") }
            assertNull("case code=$code", result)
        }
    }

    @Test
    fun fieldsFromResponseAreTrimmedToNullWhenBlankAndPartialPayloadIsAccepted() = runBlocking {
        val interceptor = CapturingInterceptor { request ->
            jsonResponse(request, """{"schemeId":"  ","issuerName":"Gate"}""")
        }
        val result = HttpBinLookupSource(ENDPOINT, client(interceptor)).lookup("489900")
        assertNotNull(result)
        assertNull(result!!.schemeId)
        assertEquals("Gate", result.issuerName)
    }

    private class CapturingInterceptor(
        private val responder: (Request) -> Response,
    ) : Interceptor {
        var requestCount: Int = 0
            private set
        var lastRequest: Request? = null
            private set
        var lastRequestBody: String? = null
            private set

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requestCount++
            lastRequest = request
            lastRequestBody = request.body?.let { body ->
                Buffer().also { body.writeTo(it) }.readUtf8()
            }
            return responder(request)
        }
    }

    private companion object {
        const val ENDPOINT = "https://bin.example.test/lookup"

        fun client(interceptor: Interceptor): OkHttpClient =
            OkHttpClient.Builder().addInterceptor(interceptor).build()

        fun jsonResponse(
            request: Request,
            body: String,
            code: Int = 200,
            mediaType: String = "application/json",
        ): Response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test")
            .body(body.toResponseBody(mediaType.toMediaType()))
            .build()
    }
}
