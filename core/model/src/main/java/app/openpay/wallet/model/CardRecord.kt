package app.openpay.wallet.model

import kotlinx.serialization.Serializable

/**
 * The only card shape that can be encrypted and persisted. There is deliberately no field for
 * a verification value: the UI never hands one to a repository, and this type is the narrow
 * waist for every storage call.
 *
 * [expiryYear] is the four-digit year. [customFaceId] references a separately encrypted image.
 */
@Serializable
data class CardRecord(
    val id: String,
    val pan: String,
    val expiryMonth: Int,
    val expiryYear: Int,
    val holderName: String = "",
    val label: String = "",
    val notes: String = "",
    val kindId: String? = null,
    val schemeId: String? = null,
    val issuerId: String? = null,
    val issuerName: String? = null,
    val customFaceId: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

/**
 * Short-lived editing state. It is not @Serializable, never enters SavedStateHandle and has no
 * verification-value field either.
 */
data class CardDraft(
    val id: String? = null,
    val pan: String = "",
    val expiryMonth: String = "",
    val expiryYear: String = "",
    val holderName: String = "",
    val label: String = "",
    val notes: String = "",
    val kindId: String? = null,
    val schemeId: String? = null,
    val issuerId: String? = null,
    val issuerName: String? = null,
    val customFaceId: String? = null,
)
