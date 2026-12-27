package no1.payamax.modules.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.InvalidKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class EncryptedTokenStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var file: File

    private class SoftwareKey : TokenKey {
        private var key = newKey()
        var isBroken = false

        override fun get(): SecretKey = if (isBroken) throw InvalidKeyException("broken") else key
        override fun reset() {
            key = newKey()
            isBroken = false
        }

        private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }

    private val tokens = AuthTokens("the-access-token", "the-refresh-token", 1234L)

    @Before
    fun setup() {
        file = File(folder.root, "auth/tokens")
    }

    @Test
    fun `when the app restarts, then the saved tokens are read back`() {
        // Arrange
        val key = SoftwareKey()
        EncryptedTokenStore(file, key).write(tokens)

        // Act
        val read = EncryptedTokenStore(file, key).read()

        // Assert
        assertEquals("the-access-token", read?.accessToken)
        assertEquals("the-refresh-token", read?.refreshToken)
        assertEquals(1234L, read?.accessTokenExpiresAtMillis)
    }

    @Test
    fun `when tokens are saved, then the file does not show them`() {
        // Arrange
        val store = EncryptedTokenStore(file, SoftwareKey())

        // Act
        store.write(tokens)

        // Assert
        val content = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(content.contains("the-access-token"))
        assertFalse(content.contains("the-refresh-token"))
        assertEquals(listOf("tokens"), file.parentFile!!.list()!!.toList())
    }

    @Test
    fun `when the key is another one, then there are no tokens`() {
        // Arrange
        EncryptedTokenStore(file, SoftwareKey()).write(tokens)

        // Act
        val read = EncryptedTokenStore(file, SoftwareKey()).read()

        // Assert
        assertNull(read)
    }

    @Test
    fun `when the file is damaged, then there are no tokens`() {
        // Arrange
        val key = SoftwareKey()
        EncryptedTokenStore(file, key).write(tokens)
        file.writeBytes(byteArrayOf(1, 2, 3))

        // Act
        val read = EncryptedTokenStore(file, key).read()

        // Assert
        assertNull(read)
    }

    @Test
    fun `when the key became unusable, then saving makes another key`() {
        // Arrange
        val key = SoftwareKey()
        val store = EncryptedTokenStore(file, key)
        key.isBroken = true

        // Act
        store.write(tokens)

        // Assert
        assertEquals("the-access-token", store.read()?.accessToken)
    }

    @Test
    fun `when the tokens are cleared, then nothing is left`() {
        // Arrange
        val store = EncryptedTokenStore(file, SoftwareKey())
        store.write(tokens)

        // Act
        store.clear()

        // Assert
        assertNull(store.read())
        assertFalse(file.exists())
    }
}
