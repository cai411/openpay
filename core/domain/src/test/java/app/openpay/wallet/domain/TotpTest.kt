package app.openpay.wallet.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpTest {
    private val rfcSecret = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    @Test
    fun rfc6238Sha1VectorsMatch() {
        val config = TotpConfig(
            issuer = "RFC",
            account = "user@example",
            secret = rfcSecret,
            digits = 8,
            periodSeconds = 30,
            algorithm = TotpAlgorithm.SHA1,
        )
        val vectors = listOf(
            59_000L to "94287082",
            1_111_111_109_000L to "07081804",
            1_111_111_111_000L to "14050471",
            1_234_567_890_000L to "89005924",
            2_000_000_000_000L to "69279037",
            20_000_000_000_000L to "65353130",
        )
        for ((timeMillis, expected) in vectors) {
            assertEquals("time $timeMillis", expected, Totp.codeAt(config, timeMillis))
        }
    }

    @Test
    fun rfc6238Sha256AndSha512VectorsMatch() {
        val sha256 = TotpConfig(
            issuer = "RFC",
            account = "user",
            secret = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII),
            digits = 8,
            algorithm = TotpAlgorithm.SHA256,
        )
        assertEquals("46119246", Totp.codeAt(sha256, 59_000L))
        assertEquals("68084774", Totp.codeAt(sha256, 1_111_111_109_000L))
        assertEquals("91819424", Totp.codeAt(sha256, 1_234_567_890_000L))

        val sha512 = TotpConfig(
            issuer = "RFC",
            account = "user",
            secret = "1234567890123456789012345678901234567890123456789012345678901234".toByteArray(Charsets.US_ASCII),
            digits = 8,
            algorithm = TotpAlgorithm.SHA512,
        )
        assertEquals("90693936", Totp.codeAt(sha512, 59_000L))
        assertEquals("25091201", Totp.codeAt(sha512, 1_111_111_109_000L))
        assertEquals("99943326", Totp.codeAt(sha512, 1_111_111_111_000L))
    }

    @Test
    fun verifierAcceptsWindowAndRejectsReplayOfSameStep() {
        val config = TotpConfig("OpenPay", "local", rfcSecret, digits = 6, algorithm = TotpAlgorithm.SHA1)
        val now = 1_700_000_000_000L
        val current = Totp.codeAt(config, now)

        val verifier = TotpVerifier(window = 1)
        assertTrue(verifier.verify(config, current, now))
        assertFalse("same step must not be accepted twice", verifier.verify(config, current, now))
        assertTrue(TotpVerifier(window = 1).verify(config, Totp.codeAt(config, now - 30_000L), now))
        assertTrue(TotpVerifier(window = 1).verify(config, Totp.codeAt(config, now + 30_000L), now))
        assertFalse(TotpVerifier(window = 1).verify(config, Totp.codeAt(config, now - 60_000L), now))
        assertFalse(TotpVerifier(window = 1).verify(config, "abcdef", now))
        assertFalse(TotpVerifier(window = 1).verify(config, "12345", now))
    }

    @Test
    fun setupVerificationCanSkipReplayGuardThenReset() {
        val config = TotpConfig("OpenPay", "local", rfcSecret)
        val now = 1_700_000_000_000L
        val code = Totp.codeAt(config, now)
        val verifier = TotpVerifier(window = 1)
        assertTrue(verifier.verify(config, code, now, enforceReplayProtection = false))
        // Binding verification did not consume the time step, so the first real authentication works.
        assertTrue(verifier.verify(config, code, now))
        assertFalse(verifier.verify(config, code, now))
        verifier.resetReplayProtection()
        assertTrue(verifier.verify(config, code, now))
    }

    @Test
    fun base32RoundTripsAndRejectsInvalidSymbols() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
        val encoded = Base32.encode(bytes)
        assertTrue(encoded.isNotEmpty())
        assertTrue(Base32.decode(encoded).contentEquals(bytes))
        // Common Google Authenticator test secret decodes to ASCII "Hello!" + 0xDE 0xAD 0xBE 0xEF.
        val hello = Base32.decode("JBSWY3DPEHPK3PXP")
        assertEquals("Hello!", hello.copyOfRange(0, 6).toString(Charsets.US_ASCII))
        assertThrows(IllegalArgumentException::class.java) { Base32.decode("INVALID!") }
        assertThrows(IllegalArgumentException::class.java) { Base32.decode("") }
    }

    @Test
    fun otpAuthUriRoundTripsAndHandlesEscaping() {
        val config = TotpConfig(
            issuer = "ACME Co",
            account = "john.doe@example.com",
            secret = Base32.decode("JBSWY3DPEHPK3PXP"),
            digits = 6,
            periodSeconds = 30,
            algorithm = TotpAlgorithm.SHA1,
        )
        val uri = OtpAuthUri.build(config)
        assertTrue(uri.startsWith("otpauth://totp/"))
        assertTrue(uri.contains("issuer=ACME%20Co"))
        val parsed = OtpAuthUri.parse(uri)
        assertEquals(config.issuer, parsed.issuer)
        assertEquals(config.account, parsed.account)
        assertTrue(config.secret.contentEquals(parsed.secret))
        assertEquals(config.digits, parsed.digits)
        assertEquals(config.algorithm, parsed.algorithm)
    }

    @Test
    fun otpAuthUriParsesIssuerFromLabelAndRejectsInvalidInput() {
        val parsed = OtpAuthUri.parse(
            "otpauth://totp/ACME%20Co:john%40example.com?secret=JBSWY3DPEHPK3PXP&digits=6&period=30",
        )
        assertEquals("ACME Co", parsed.issuer)
        assertEquals("john@example.com", parsed.account)

        assertThrows(IllegalArgumentException::class.java) {
            OtpAuthUri.parse("otpauth://hotp/ACME:john?secret=JBSWY3DPEHPK3PXP&counter=1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OtpAuthUri.parse("https://example.com/?secret=JBSWY3DPEHPK3PXP")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OtpAuthUri.parse("otpauth://totp/ACME:john?issuer=ACME")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OtpAuthUri.parse("otpauth://totp/ACME:john?secret=JBSWY3DPEHPK3PXP&digits=10")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OtpAuthUri.parse("otpauth://totp/ACME:john?secret=JBSWY3DPEHPK3PXP&algorithm=MD5")
        }
    }
}
