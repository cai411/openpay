package app.openpay.wallet.domain

import app.openpay.wallet.domain.repositories.SettingsRepository
import app.openpay.wallet.domain.usecase.BinLookupResult
import app.openpay.wallet.domain.usecase.CardRecognitionUseCase
import app.openpay.wallet.domain.usecase.RecognitionSource
import app.openpay.wallet.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardRecognitionUseCaseTest {
    private val catalog = SampleConfig.catalog()
    private val identifier = CardIdentifier(catalog)

    @Test
    fun offlineAndDisabledModesNeverInvokeNetworkSource() = runBlocking {
        FakeSettings(AppSettings(offlineMode = true, binLookupEnabled = true)).use { settings ->
            val fake = RecordingBin()
            val useCase = CardRecognitionUseCase(identifier, catalog, fake, settings)
            val pan = PanFactory.luhnValid("489900")
            val result = useCase.recognize(pan)
            assertEquals(RecognitionSource.LOCAL_ONLY, result.source)
            assertFalse(result.networkAttempted)
            assertEquals(0, fake.calls)
            assertEquals("gate", result.issuerId)
            assertEquals("sample-gate-virtual", result.identification.matchedRuleId)
        }

        FakeSettings(AppSettings(offlineMode = false, binLookupEnabled = false)).use { settings ->
            val fake = RecordingBin()
            val useCase = CardRecognitionUseCase(identifier, catalog, fake, settings)
            val result = useCase.recognize(PanFactory.luhnValid("489900"))
            assertEquals(RecognitionSource.LOCAL_ONLY, result.source)
            assertEquals(0, fake.calls)
        }
    }

    @Test
    fun onlineSourceReceivesOnlyPrefixAndCanRefineIssuer() = runBlocking {
        FakeSettings(AppSettings(offlineMode = false, binLookupEnabled = true)).use { settings ->
            val fake = RecordingBin(
                BinLookupResult(schemeId = "visa", issuerId = "gate", issuerName = "Gate Remote"),
            )
            val useCase = CardRecognitionUseCase(identifier, catalog, fake, settings)
            val pan = PanFactory.luhnValid("424242")
            val result = useCase.recognize(pan)
            assertEquals(RecognitionSource.BIN_SERVICE, result.source)
            assertEquals(1, fake.calls)
            assertEquals(pan.take(8), fake.lastPrefix)
            assertFalse(fake.lastPrefix!!.contains(pan.drop(8)))
            assertEquals("gate", result.issuerId)
            assertEquals("Gate 虚拟卡", result.issuerName)
            assertEquals("visa", result.schemeId)
        }
    }

    @Test
    fun networkFailureFallsBackToLocalRules() = runBlocking {
        FakeSettings(AppSettings(offlineMode = false, binLookupEnabled = true)).use { settings ->
            val fake = RecordingBin(failure = true)
            val useCase = CardRecognitionUseCase(identifier, catalog, fake, settings)
            val pan = PanFactory.luhnValid("555555")
            val result = useCase.recognize(pan)
            assertTrue(result.networkAttempted)
            assertEquals(RecognitionSource.LOCAL_FALLBACK, result.source)
            assertEquals("mastercard", result.schemeId)
            assertNull(result.issuerId)
            assertEquals(1, fake.calls)
        }
    }

    @Test
    fun shortInputDoesNotTriggerNetwork() = runBlocking {
        FakeSettings(AppSettings(offlineMode = false, binLookupEnabled = true)).use { settings ->
            val fake = RecordingBin()
            val useCase = CardRecognitionUseCase(identifier, catalog, fake, settings)
            val result = useCase.recognize("42424")
            assertEquals(0, fake.calls)
            assertFalse(result.networkAttempted)
            assertEquals(RecognitionSource.LOCAL_ONLY, result.source)
        }
    }

    private class RecordingBin(
        private val answer: BinLookupResult? = BinLookupResult(schemeId = "visa", issuerId = "gate", issuerName = "Gate"),
        private val failure: Boolean = false,
    ) : app.openpay.wallet.domain.usecase.BinLookupSource {
        var calls = 0
        var lastPrefix: String? = null
        override suspend fun lookup(binPrefix: String): BinLookupResult? {
            calls++
            lastPrefix = binPrefix
            if (failure) throw IllegalStateException("simulated timeout")
            return answer
        }
    }

    private class FakeSettings(initial: AppSettings) : SettingsRepository, AutoCloseable {
        private val flow = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = flow
        override suspend fun current(): AppSettings = flow.first()
        override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings {
            val next = transform(flow.value)
            flow.value = next
            return next
        }
        override fun close() = Unit
    }
}
