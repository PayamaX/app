package no1.payamax.modules.auth

import mockwebserver3.MockResponse
import java.io.IOException

/** Gives [token], or [refreshedToken] once [token] was refused. Null stands for no session. */
class FakeAccessTokens(
    var token: String? = "token",
    private val refreshedToken: String? = null,
    var failure: IOException? = null,
) : AccessTokens {
    override suspend fun get(refused: String?): String {
        failure?.let { throw it }
        if (refused != null && refused == token) token = refreshedToken
        return token ?: throw SignInRequiredException()
    }
}

class FakeTokenStore(var saved: AuthTokens? = null) : TokenStore {
    override fun read() = saved
    override fun write(tokens: AuthTokens) {
        saved = tokens
    }

    override fun clear() {
        saved = null
    }
}

fun jsonResponse(code: Int, body: String): MockResponse =
    MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()
