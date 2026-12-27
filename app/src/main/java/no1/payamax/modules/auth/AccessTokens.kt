package no1.payamax.modules.auth

import no1.payamax.api.infrastructure.ClientException
import java.io.IOException

/** There is no session, or the server ended it: the user has to sign in (again). */
class SignInRequiredException : Exception("Sign-in is required")

/** Gives the access token to call the API with. Never shows any UI, so background work can use it. */
interface AccessTokens {
    /**
     * A token that is valid for the next moments, refreshed first if needed. Pass the token the API
     * [refused] to get another one even if that one has not expired.
     *
     * @throws SignInRequiredException if only signing in can give a token
     * @throws IOException if the token could not be refreshed now, such as without a network
     */
    @Throws(SignInRequiredException::class, IOException::class)
    suspend fun get(refused: String? = null): String
}

/** Runs [call] with an access token, and once more with a new one if the API refuses the first. */
suspend fun <T> AccessTokens.authorized(call: suspend (accessToken: String) -> T): T {
    val token = get()
    return try {
        call(token)
    } catch (e: ClientException) {
        if (e.statusCode != HTTP_UNAUTHORIZED) throw e
        call(get(refused = token))
    }
}

const val HTTP_UNAUTHORIZED = 401
const val HTTP_FORBIDDEN = 403
