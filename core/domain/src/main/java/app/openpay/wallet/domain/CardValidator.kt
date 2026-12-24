package app.openpay.wallet.domain

import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardDraft
import java.time.YearMonth

enum class CardField { PAN, EXPIRY, HOLDER, LABEL, NOTES }

data class CardValidationResult(val errors: Map<CardField, String>) {
    val isValid: Boolean get() = errors.isEmpty()
    fun error(field: CardField): String? = errors[field]
}

object CardValidator {
    const val MAX_HOLDER_LENGTH = 26
    const val MAX_LABEL_LENGTH = 24
    const val MAX_NOTES_LENGTH = 200

    /** Validates the non-verification fields only; the draft type deliberately has no CVV. */
    fun validate(
        draft: CardDraft,
        catalog: CardCatalog,
        now: YearMonth = YearMonth.now(),
    ): CardValidationResult {
        val errors = mutableMapOf<CardField, String>()
        val digits = CardNumberFormatter.digitsOnly(draft.pan)
        val identification = CardIdentifier(catalog).identify(digits)
        when {
            digits.isEmpty() -> errors[CardField.PAN] = "请输入卡号"
            !identification.schemeRecognized -> errors[CardField.PAN] = "暂不支持该卡组织或前缀"
            !identification.lengthValid -> errors[CardField.PAN] = "卡号长度不符合该卡种"
            !identification.luhnValid && catalog.scheme(identification.schemeId)?.luhnRequired != false ->
                errors[CardField.PAN] = "卡号校验失败，请检查后重试"
        }

        val month = draft.expiryMonth.toIntOrNull()
        val year = ExpiryValidator.normalizeYear(draft.expiryYear)
        if (month == null || year == null || !ExpiryValidator.isValid(month, year, now)) {
            errors[CardField.EXPIRY] = "请输入有效的未来有效期（月/年）"
        }
        if (draft.holderName.length > MAX_HOLDER_LENGTH) {
            errors[CardField.HOLDER] = "持卡人姓名不能超过 $MAX_HOLDER_LENGTH 个字符"
        }
        if (draft.label.length > MAX_LABEL_LENGTH) {
            errors[CardField.LABEL] = "卡片标签不能超过 $MAX_LABEL_LENGTH 个字符"
        }
        if (draft.notes.length > MAX_NOTES_LENGTH) {
            errors[CardField.NOTES] = "备注不能超过 $MAX_NOTES_LENGTH 个字符"
        }
        return CardValidationResult(errors)
    }
}
