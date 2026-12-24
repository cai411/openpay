package app.openpay.wallet.security.crypto

import javax.crypto.SecretKey

/** Abstraction exists so AES-GCM logic can be unit-tested without an Android Keystore. */
interface SecretKeyProvider {
    fun getOrCreate(alias: String): SecretKey
    fun deleteKey(alias: String)
}
