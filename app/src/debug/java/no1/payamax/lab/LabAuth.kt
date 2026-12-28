package no1.payamax.lab

import com.google.gson.JsonParser
import no1.payamax.BuildConfig
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The secrets of one login attempt: [state] ties the redirect to it, [verifier] the code (PKCE). */
data class LabLogin(val state: String, val verifier: String) {
    companion object {
        fun create() = LabLogin(state = randomToken(), verifier = randomToken())
    }
}

data class LabTokens(val access: String, val refresh: String?)

class LabHttpException(val status: Int, detail: String) : IOException("HTTP $status $detail".trim())

/** Logs the admin in on the website's login page, as the public Keycloak client `AMP`. */
class LabAuth(realmUrl: String, private val http: OkHttpClient) {
    private val endpoint = "${realmUrl.trimEnd('/')}/protocol/openid-connect".toHttpUrl()

    fun loginUrl(login: LabLogin): HttpUrl = endpoint.newBuilder()
        .addPathSegment("auth")
        .addQueryParameter("client_id", CLIENT_ID)
        .addQueryParameter("response_type", "code")
        .addQueryParameter("redirect_uri", REDIRECT_URI)
        .addQueryParameter("scope", "openid")
        .addQueryParameter("state", login.state)
        .addQueryParameter("code_challenge", challengeOf(login.verifier))
        .addQueryParameter("code_challenge_method", "S256")
        .build()

    /**
     * The page that logs the browser out of the website. An account that is not an admin's is refused on
     * the login page itself, so the app gets no token to [logout] with, and that account would stay in use.
     */
    fun logoutUrl(): HttpUrl = endpoint.newBuilder()
        .addPathSegment("logout")
        .addQueryParameter("client_id", CLIENT_ID)
        .build()

    /** Blocking. */
    fun exchange(code: String, login: LabLogin): LabTokens = requestTokens(
        "grant_type" to "authorization_code",
        "code" to code,
        "redirect_uri" to REDIRECT_URI,
        "code_verifier" to login.verifier,
    )

    /** Blocking. */
    fun refresh(refreshToken: String): LabTokens = requestTokens(
        "grant_type" to "refresh_token",
        "refresh_token" to refreshToken,
    )

    /**
     * Blocking. Ends the whole login session, so the browser is logged out of the website too and the
     * next login asks for an account again.
     */
    fun logout(refreshToken: String) {
        val form = FormBody.Builder().add("client_id", CLIENT_ID).add("refresh_token", refreshToken).build()
        val request = Request.Builder().url(endpoint.newBuilder().addPathSegment("logout").build()).post(form).build()
        try {
            http.fetch(request)
        } catch (e: LabHttpException) {
            // Keycloak answers 400 when the session is already over.
            if (e.status != 400) throw e
        }
    }

    private fun requestTokens(vararg fields: Pair<String, String>): LabTokens {
        val form = FormBody.Builder().add("client_id", CLIENT_ID)
        for ((name, value) in fields) form.add(name, value)
        val request = Request.Builder().url(endpoint.newBuilder().addPathSegment("token").build()).post(form.build()).build()
        val json = JsonParser.parseString(http.fetch(request)).asJsonObject
        return LabTokens(json["access_token"].asString, json["refresh_token"]?.asString)
    }

    companion object {
        const val CLIENT_ID = "AMP"
        /** Its own path: the app's sign-in receives `/login` on the same scheme. */
        const val REDIRECT_URI = "${BuildConfig.AUTH_REDIRECT_SCHEME}://auth/lab"
    }
}

/** The body of a successful response; throws [LabHttpException] for any other. */
internal fun OkHttpClient.fetch(request: Request): String = newCall(request).execute().use { response ->
    val body = response.body.string()
    if (!response.isSuccessful) throw LabHttpException(response.code, body.take(300))
    body
}

/**
 * Whether [accessToken] has the ADMIN role of the client `AMP`, which the API asks for. Its signature
 * is left to the API: this only turns other users away at the login.
 */
internal fun isAdmin(accessToken: String): Boolean = try {
    val claims = String(Base64.getUrlDecoder().decode(accessToken.split('.')[1]), Charsets.UTF_8)
    JsonParser.parseString(claims).asJsonObject
        .getAsJsonObject("resource_access")?.getAsJsonObject(LabAuth.CLIENT_ID)?.getAsJsonArray("roles")
        ?.any { it.asString == "ADMIN" } ?: false
} catch (_: RuntimeException) {
    false
}

internal fun challengeOf(verifier: String): String =
    base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

private fun randomToken(): String = base64Url(ByteArray(32).also { SecureRandom().nextBytes(it) })

private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
