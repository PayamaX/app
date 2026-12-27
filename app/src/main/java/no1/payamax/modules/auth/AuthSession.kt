package no1.payamax.modules.auth

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** The signed-in user's session: keeps the tokens and refreshes them, one caller at a time. */
class AuthSession(
    private val store: TokenStore,
    private val endpoint: TokenEndpoint,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : AccessTokens {
    private val mutex = Mutex()
    private var isLoaded = false
    private var tokens: AuthTokens? = null

    override suspend fun get(refused: String?): String = locked {
        if (!isLoaded) {
            tokens = store.read()
            isLoaded = true
        }
        val current = tokens ?: throw SignInRequiredException()
        if (current.accessToken != refused && nowMillis() < current.accessTokenExpiresAtMillis - EXPIRY_MARGIN_MILLIS) {
            return@locked current.accessToken
        }
        val refreshed = try {
            endpoint.refresh(current.refreshToken ?: throw InvalidGrantException())
        } catch (_: InvalidGrantException) {
            tokens = null
            store.clear()
            throw SignInRequiredException()
        }
        save(refreshed)
        refreshed.accessToken
    }

    /** Starts a session with the [code] of a sign-in. */
    @Throws(InvalidGrantException::class, IOException::class)
    suspend fun signIn(code: String, codeVerifier: String) = locked {
        save(endpoint.exchange(code, codeVerifier))
    }

    private fun save(value: AuthTokens) {
        tokens = value
        isLoaded = true
        try {
            store.write(value)
        } catch (e: Exception) {
            // The session still works until the app is closed.
            Log.e(TAG, "Tokens could not be saved: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Not cancellable, because a refresh token that was replaced by the server but not saved here
     * would end the session.
     */
    private suspend fun <T> locked(block: () -> T): T = mutex.withLock {
        withContext(NonCancellable + Dispatchers.IO) { block() }
    }

    private companion object {
        const val TAG = "AuthSession"
        const val EXPIRY_MARGIN_MILLIS = 30_000L
    }
}
