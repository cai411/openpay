package app.openpay.wallet.domain.usecase

/** Fetches public issuer art bytes for a catalog issuer identifier. */
fun interface IssuerArtSource {
    suspend fun fetch(issuerId: String): ByteArray?
}
