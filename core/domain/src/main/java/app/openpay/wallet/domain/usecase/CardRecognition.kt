package app.openpay.wallet.domain.usecase

import app.openpay.wallet.domain.CardIdentification
import app.openpay.wallet.domain.CardIdentifier
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.repositories.SettingsRepository
import app.openpay.wallet.model.CardCatalog

data class BinLookupResult(
    val schemeId: String? = null,
    val kindId: String? = null,
    val issuerId: String? = null,
    val issuerName: String? = null,
)

/** A source receives only the normalized 6-8 leading digits; it must never see a full PAN. */
fun interface BinLookupSource {
    suspend fun lookup(binPrefix: String): BinLookupResult?
}

enum class RecognitionSource { LOCAL_ONLY, BIN_SERVICE, LOCAL_FALLBACK }

data class CardRecognition(
    val identification: CardIdentification,
    val schemeId: String?,
    val kindId: String?,
    val issuerId: String?,
    val issuerName: String?,
    val source: RecognitionSource,
    val networkAttempted: Boolean,
)

/**
 * Local rules are always authoritative first. The optional BIN service may refine the result
 * only when both privacy switches permit it; any failure silently keeps the local answer.
 */
class CardRecognitionUseCase(
    private val identifier: CardIdentifier,
    private val catalog: CardCatalog,
    private val binLookup: BinLookupSource,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun recognize(raw: String, allowNetwork: Boolean = true): CardRecognition {
        val digits = CardNumberFormatter.digitsOnly(raw)
        val local = identifier.identify(digits)
        val localIssuerName = catalog.issuer(local.issuerId)?.displayName
        if (!allowNetwork || digits.length < MIN_BIN_LENGTH || !settingsRepository.current().binNetworkAllowed) {
            return CardRecognition(
                identification = local,
                schemeId = local.schemeId,
                kindId = local.kindId,
                issuerId = local.issuerId,
                issuerName = localIssuerName,
                source = RecognitionSource.LOCAL_ONLY,
                networkAttempted = false,
            )
        }

        val prefix = identifier.networkPrefix(digits)
        val remote = runCatching { binLookup.lookup(prefix) }.getOrNull()
        if (remote == null) {
            return CardRecognition(
                identification = local,
                schemeId = local.schemeId,
                kindId = local.kindId,
                issuerId = local.issuerId,
                issuerName = localIssuerName,
                source = RecognitionSource.LOCAL_FALLBACK,
                networkAttempted = true,
            )
        }
        val remoteIssuerId = remote.issuerId?.takeIf { it.isNotBlank() } ?: local.issuerId
        return CardRecognition(
            identification = local,
            schemeId = remote.schemeId?.takeIf { catalog.scheme(it) != null } ?: local.schemeId,
            kindId = remote.kindId?.takeIf { catalog.kind(it) != null } ?: local.kindId,
            issuerId = remoteIssuerId,
            issuerName = catalog.issuer(remoteIssuerId)?.displayName ?: remote.issuerName?.takeIf { it.isNotBlank() } ?: localIssuerName,
            source = RecognitionSource.BIN_SERVICE,
            networkAttempted = true,
        )
    }

    companion object {
        const val MIN_BIN_LENGTH = 6
    }
}
