package no1.payamax.modules.auth

import android.util.Log
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the tokens across app restarts. */
interface TokenStore {
    /** The saved tokens, or null if there are none or they cannot be read. */
    fun read(): AuthTokens?
    fun write(tokens: AuthTokens)
    fun clear()
}

/** The key that encrypts the tokens. */
interface TokenKey {
    /** Creates the key if there is none. */
    fun get(): SecretKey

    /** Deletes the key, so that [get] creates another. */
    fun reset()
}

/** Keeps the tokens in [file], encrypted with AES-GCM. The file holds the IV and then the ciphertext. */
class EncryptedTokenStore(private val file: File, private val key: TokenKey) : TokenStore {

    override fun read(): AuthTokens? {
        if (!file.isFile) return null
        return try {
            val content = file.readBytes()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key.get(), GCMParameterSpec(TAG_BITS, content, 0, IV_BYTES))
            Json.decodeFromString<AuthTokens>(
                cipher.doFinal(content, IV_BYTES, content.size - IV_BYTES).decodeToString()
            )
        } catch (e: Exception) {
            // Only the type: a parsing error can quote what it was parsing.
            Log.w(TAG, "Saved tokens are unreadable: ${e.javaClass.simpleName}")
            null
        }
    }

    override fun write(tokens: AuthTokens) {
        val plain = Json.encodeToString(tokens).encodeToByteArray()
        val content = try {
            encrypt(plain)
        } catch (_: GeneralSecurityException) {
            // The key can become unusable, such as after a system update.
            key.reset()
            encrypt(plain)
        }
        file.parentFile?.mkdirs()
        val written = File(file.path + ".tmp")
        written.writeBytes(content)
        Files.move(written.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun clear() {
        file.delete()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key.get())
        return cipher.iv + cipher.doFinal(plain)
    }

    private companion object {
        const val TAG = "TokenStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
