package app.openpay.wallet.model

/**
 * Explicit outcome of a card save. The UI must distinguish form validation from a storage or
 * Keystore failure; neither variant contains card data or a verification value.
 */
sealed interface CardSaveResult {
    data class Saved(val id: String) : CardSaveResult
    data class Invalid(val messages: List<String>) : CardSaveResult
    data class Failed(val message: String) : CardSaveResult
}
