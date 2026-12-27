package no1.payamax.modules.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A key in the Android Keystore, which never leaves it. */
class KeystoreTokenKey : TokenKey {
    private val keyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    override fun get(): SecretKey = keyStore.getKey(ALIAS, null) as? SecretKey ?: create()

    override fun reset() = keyStore.deleteEntry(ALIAS)

    private fun create(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "payamax_auth_tokens"
    }
}
