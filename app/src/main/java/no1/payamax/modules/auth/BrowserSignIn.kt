package no1.payamax.modules.auth

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import java.io.IOException

enum class SignInResult { SignedIn, Cancelled, Failed }

/**
 * Signs in or registers on Keycloak's own page, in the browser. AppAuth makes the PKCE verifier and
 * the `state`, and checks the `state` that comes back.
 */
class BrowserSignIn(
    private val context: Context,
    private val config: AuthConfig,
    private val session: AuthSession,
) {
    /** The intent to start for a result, which goes to [finish]. Null if no browser can open it. */
    suspend fun intent(): Intent? = withContext(Dispatchers.IO) {
        val request = AuthorizationRequest.Builder(
            AuthorizationServiceConfiguration(config.authorizationUrl.toUri(), config.tokenUrl.toUri()),
            AuthConfig.CLIENT_ID,
            ResponseTypeValues.CODE,
            AuthConfig.REDIRECT_URI.toUri(),
        ).setScope(AuthConfig.SCOPE).build()
        val service = AuthorizationService(context)
        try {
            service.getAuthorizationRequestIntent(request)
        } catch (_: ActivityNotFoundException) {
            null
        } finally {
            service.dispose()
        }
    }

    /** Completes the sign-in with the [data] of the activity result. */
    suspend fun finish(data: Intent?): SignInResult {
        val response = data?.let(AuthorizationResponse::fromIntent)
        val code = response?.authorizationCode
        val codeVerifier = response?.request?.codeVerifier
        if (code == null || codeVerifier == null) {
            val error = data?.let(AuthorizationException::fromIntent)
            return if (error == null || error in CANCELLATIONS) {
                SignInResult.Cancelled
            } else {
                Log.w(TAG, "Sign-in failed: ${error.error ?: error.code}")
                SignInResult.Failed
            }
        }
        return try {
            session.signIn(code, codeVerifier)
            SignInResult.SignedIn
        } catch (e: InvalidGrantException) {
            Log.w(TAG, "Sign-in failed", e)
            SignInResult.Failed
        } catch (e: IOException) {
            Log.w(TAG, "Sign-in failed", e)
            SignInResult.Failed
        }
    }

    private companion object {
        const val TAG = "BrowserSignIn"
        val CANCELLATIONS = setOf(
            AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW,
            AuthorizationException.GeneralErrors.PROGRAM_CANCELED_AUTH_FLOW,
            AuthorizationException.AuthorizationRequestErrors.ACCESS_DENIED,
        )
    }
}
