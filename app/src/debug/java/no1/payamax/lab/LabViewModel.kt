package no1.payamax.lab

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import no1.payamax.R
import no1.payamax.services.RankedOriginProcessor
import no1.payamax.services.UsabilityProcessorEngine
import okhttp3.OkHttpClient
import org.koin.java.KoinJavaComponent
import java.io.IOException

data class LabError(
    @param:StringRes val message: Int,
    val detail: String? = null,
    /** The browser is still logged in to the website. */
    val logoutFailed: Boolean = false,
)

data class LabUiState(
    val loggedIn: Boolean = false,
    val loading: Boolean = false,
    val results: List<LabResult> = emptyList(),
    /** Flagged reports on the server; null until the first page is loaded. */
    val total: Long? = null,
    val hasMore: Boolean = false,
    val error: LabError? = null,
)

/** Tokens are only kept in memory, so the admin logs in again after the app is closed. */
class LabViewModel(private val saved: SavedStateHandle) : ViewModel() {
    // Not the app's client, which logs whole requests in debug builds and so would log the tokens.
    private val http = OkHttpClient()
    private val auth = LabAuth(AUTH_REALM_URL, http)
    private val api = LabReportsApi(API_URL, http)
    private val engine = KoinJavaComponent.get<UsabilityProcessorEngine>(UsabilityProcessorEngine::class.java)
    private val rankedOrigins = KoinJavaComponent.get<RankedOriginProcessor>(RankedOriginProcessor::class.java)

    /** String resources of the rules' names, by key. */
    val ruleNames: Map<String, Int> get() = engine.ruleNames

    private var tokens: LabTokens? = null
    private var nextPage = 0

    private val _state = MutableStateFlow(LabUiState())
    val state: StateFlow<LabUiState> = _state.asStateFlow()

    /** Starts a login and returns the page to open for it in the browser. */
    fun startLogin(): Uri {
        val login = LabLogin.create()
        // The system may close the app while the browser is open.
        saved[KEY_STATE] = login.state
        saved[KEY_VERIFIER] = login.verifier
        return Uri.parse(auth.loginUrl(login).toString())
    }

    /** The page to open in the browser to log out of the website, for logging in with another account. */
    fun logoutPage(): Uri = Uri.parse(auth.logoutUrl().toString())

    fun noBrowser() = _state.update { it.copy(error = LabError(R.string.lab_error_no_browser)) }

    /** Takes the browser's [redirect] back from the login page. */
    fun finishLogin(redirect: Uri) {
        val state = saved.get<String>(KEY_STATE)
        val verifier = saved.get<String>(KEY_VERIFIER)
        // Any app or page can open the redirect address; only an answer to our own login counts.
        if (state == null || verifier == null || redirect.getQueryParameter("state") != state) return
        saved.remove<String>(KEY_STATE)
        saved.remove<String>(KEY_VERIFIER)

        val code = redirect.getQueryParameter("code")
        if (code == null) {
            val reason = redirect.getQueryParameter("error_description") ?: redirect.getQueryParameter("error")
            _state.update { it.copy(error = LabError(R.string.lab_error_login, reason)) }
            return
        }
        _state.value = LabUiState(loading = true)
        viewModelScope.launch {
            try {
                tokens = withContext(Dispatchers.IO) { auth.exchange(code, LabLogin(state, verifier)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = LabUiState(error = LabError(R.string.lab_error_login, e.message))
                return@launch
            }
            if (!isAdmin(checkNotNull(tokens).access)) {
                endSession(LabError(R.string.lab_error_not_admin))
                return@launch
            }
            _state.value = LabUiState(loggedIn = true)
            reload()
        }
    }

    fun reload() {
        if (_state.value.loading) return
        nextPage = 0
        _state.update { it.copy(results = emptyList(), total = null, hasMore = false) }
        loadMore()
    }

    fun loadMore() {
        if (_state.value.loading || tokens == null) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val (page, results) = withContext(Dispatchers.IO) {
                    val page = withFreshToken { api.flagged(nextPage, it) }
                    page to page.content.map { runRules(it, engine, rankedOrigins::hasUserOverride) }
                }
                nextPage++
                _state.update {
                    it.copy(
                        loading = false,
                        // Reports flagged meanwhile move the pages, so one may come twice.
                        results = (it.results + results).distinctBy { result -> result.report.globalId },
                        total = page.page.totalElements,
                        hasMore = nextPage < page.page.totalPages,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** Access tokens last a few minutes; a refused one is renewed once. Blocking. */
    private fun <T> withFreshToken(call: (String) -> T): T {
        val current = checkNotNull(tokens)
        try {
            return call(current.access)
        } catch (e: LabHttpException) {
            if (e.status != 401 || current.refresh == null) throw e
        }
        val renewed = try {
            auth.refresh(current.refresh)
        } catch (e: LabHttpException) {
            // Keycloak answers 400 once the session is over.
            throw if (e.status == 400) LabHttpException(401, e.message.orEmpty()) else e
        }
        tokens = renewed
        return call(renewed.access)
    }

    private suspend fun fail(e: Exception) {
        when ((e as? LabHttpException)?.status) {
            401 -> endSession(LabError(R.string.lab_error_session, e.message))
            // Back to the login, to use another account.
            403 -> endSession(LabError(R.string.lab_error_not_admin, e.message))
            else -> _state.update { it.copy(loading = false, error = LabError(R.string.lab_error_load, e.message)) }
        }
    }

    /** Logs out here and on the website, whose session would otherwise log the same account in again. */
    private suspend fun endSession(error: LabError) {
        val refresh = tokens?.refresh
        tokens = null
        _state.value = LabUiState(loading = true)
        val loggedOut = try {
            if (refresh != null) withContext(Dispatchers.IO) { auth.logout(refresh) }
            refresh != null
        } catch (_: IOException) {
            false
        }
        _state.value = LabUiState(error = error.copy(logoutFailed = !loggedOut))
    }

    private companion object {
        // Always the live servers, whichever ones the rest of the debug build uses. They belong
        // together: the API only accepts logins from its own realm.
        const val API_URL = "https://api.pax.no1.ir:1443"
        const val AUTH_REALM_URL = "https://auth.pax.no1.ir:1443/realms/pax"
        const val KEY_STATE = "login_state"
        const val KEY_VERIFIER = "login_verifier"
    }
}
