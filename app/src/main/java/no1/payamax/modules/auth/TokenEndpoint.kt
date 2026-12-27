package no1.payamax.modules.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import no1.payamax.BuildConfig
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** The names Keycloak knows this app by. */
class AuthConfig(realmUrl: String) {
    private val protocolUrl = realmUrl.trimEnd('/') + "/protocol/openid-connect"
    val authorizationUrl = "$protocolUrl/auth"
    val tokenUrl = "$protocolUrl/token"

    companion object {
        const val CLIENT_ID = "AND"
        const val REDIRECT_URI = "${BuildConfig.AUTH_REDIRECT_SCHEME}://auth/login"

        /** `offline_access` gives a refresh token that lasts weeks between reports, not minutes. */
        const val SCOPE = "openid offline_access"
    }
}

/** The code or refresh token is no longer good (`invalid_grant`). */
class InvalidGrantException : Exception("invalid_grant")

/**
 * Gets tokens from Keycloak. Has its own HTTP client: the one of the API logs whole requests and
 * responses in debug builds.
 */
class TokenEndpoint(
    private val config: AuthConfig,
    private val client: OkHttpClient = OkHttpClient(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    @Throws(InvalidGrantException::class, IOException::class)
    fun exchange(code: String, codeVerifier: String): AuthTokens = request(
        previousRefreshToken = null,
        "grant_type" to "authorization_code",
        "code" to code,
        "code_verifier" to codeVerifier,
        "redirect_uri" to AuthConfig.REDIRECT_URI,
    )

    @Throws(InvalidGrantException::class, IOException::class)
    fun refresh(refreshToken: String): AuthTokens = request(
        previousRefreshToken = refreshToken,
        "grant_type" to "refresh_token",
        "refresh_token" to refreshToken,
    )

    private fun request(previousRefreshToken: String?, vararg fields: Pair<String, String>): AuthTokens {
        val form = FormBody.Builder().add("client_id", AuthConfig.CLIENT_ID)
        for ((name, value) in fields) form.add(name, value)
        val requestedAt = nowMillis()
        client.newCall(Request.Builder().url(config.tokenUrl).post(form.build()).build()).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                val error = parse<TokenError>(body)?.error
                if (response.code == 400 && error == "invalid_grant") throw InvalidGrantException()
                throw IOException("Token endpoint answered ${response.code} ${error.orEmpty()}".trim())
            }
            val tokens = parse<TokenResponse>(body) ?: throw IOException("Token endpoint sent an unreadable answer")
            return AuthTokens(
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken ?: previousRefreshToken,
                accessTokenExpiresAtMillis = requestedAt + tokens.expiresInSeconds * 1000,
            )
        }
    }

    /** Null if unreadable. The error is dropped, because it quotes the text, which can hold tokens. */
    private inline fun <reified T> parse(body: String): T? = try {
        json.decodeFromString<T>(body)
    } catch (_: SerializationException) {
        null
    }

    @Serializable
    private class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresInSeconds: Long = 0,
    )

    @Serializable
    private class TokenError(val error: String? = null)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
