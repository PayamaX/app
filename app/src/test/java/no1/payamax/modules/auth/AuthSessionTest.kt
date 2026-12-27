package no1.payamax.modules.auth

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.IOException

class AuthSessionTest {

    private val server = MockWebServer()
    private var now = 1_000_000L

    @Before
    fun setup() = server.start()

    @After
    fun tearDown() = server.close()

    private fun session(store: TokenStore): AuthSession {
        val config = AuthConfig(server.url("/realms/pax").toString())
        return AuthSession(store, TokenEndpoint(config, nowMillis = { now }), nowMillis = { now })
    }

    private fun tokens(access: String, refresh: String? = "refresh-1", expiresIn: Long = 300_000) =
        AuthTokens(access, refresh, now + expiresIn)

    private fun enqueueTokens(access: String, refresh: String?) {
        val refreshField = refresh?.let { ""","refresh_token":"$it"""" }.orEmpty()
        server.enqueue(jsonResponse(200, """{"access_token":"$access","expires_in":300,"token_type":"Bearer"$refreshField}"""))
    }

    private fun RecordedRequest.form(): Map<String, String?> {
        val url = "http://localhost/?${body!!.utf8()}".toHttpUrl()
        return url.queryParameterNames.associateWith { url.queryParameter(it) }
    }

    @Test
    fun `when nobody signed in, then sign-in is required and nothing is requested`() {
        // Arrange
        val session = session(FakeTokenStore())

        // Act
        assertThrows(SignInRequiredException::class.java) { runBlocking { session.get() } }

        // Assert
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `when the access token is still valid, then it is used as it is`() = runBlocking {
        // Arrange
        val session = session(FakeTokenStore(tokens("access-1")))

        // Act
        val token = session.get()

        // Assert
        assertEquals("access-1", token)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `when the access token is about to expire, then it is refreshed and the new tokens are saved`() = runBlocking {
        // Arrange
        val store = FakeTokenStore(tokens("access-1", expiresIn = 10_000))
        enqueueTokens("access-2", "refresh-2")

        // Act
        val token = session(store).get()

        // Assert
        assertEquals("access-2", token)
        assertEquals("access-2", store.saved?.accessToken)
        assertEquals("refresh-2", store.saved?.refreshToken)
        assertEquals(now + 300_000, store.saved?.accessTokenExpiresAtMillis)
        val request = server.takeRequest()
        assertEquals("/realms/pax/protocol/openid-connect/token", request.url.encodedPath)
        assertEquals(
            mapOf("client_id" to "Android", "grant_type" to "refresh_token", "refresh_token" to "refresh-1"),
            request.form(),
        )
    }

    @Test
    fun `when a refresh returns no refresh token, then the old one is kept`() = runBlocking {
        // Arrange
        val store = FakeTokenStore(tokens("access-1", expiresIn = 0))
        enqueueTokens("access-2", null)

        // Act
        session(store).get()

        // Assert
        assertEquals("refresh-1", store.saved?.refreshToken)
    }

    @Test
    fun `when several callers need a refresh, then only one is made`() = runBlocking {
        // Arrange
        val session = session(FakeTokenStore(tokens("access-1", expiresIn = 0)))
        enqueueTokens("access-2", "refresh-2")

        // Act
        val received = List(10) { async { session.get() } }.awaitAll()

        // Assert
        assertEquals(List(10) { "access-2" }, received)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `when the refresh token is rejected, then the tokens are cleared and sign-in is required`() {
        // Arrange
        val store = FakeTokenStore(tokens("access-1", expiresIn = 0))
        val session = session(store)
        server.enqueue(jsonResponse(400, """{"error":"invalid_grant","error_description":"Offline session not active"}"""))

        // Act
        assertThrows(SignInRequiredException::class.java) { runBlocking { session.get() } }

        // Assert
        assertNull(store.saved)
        assertThrows(SignInRequiredException::class.java) { runBlocking { session.get() } }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `when the server fails, then the tokens are kept and a later refresh works`() = runBlocking {
        // Arrange
        val store = FakeTokenStore(tokens("access-1", expiresIn = 0))
        val session = session(store)
        server.enqueue(jsonResponse(503, "<html>down</html>"))
        enqueueTokens("access-2", "refresh-2")

        // Act
        assertThrows(IOException::class.java) { runBlocking { session.get() } }
        val savedAfterFailure = store.saved?.refreshToken
        val token = session.get()

        // Assert
        assertEquals("refresh-1", savedAfterFailure)
        assertEquals("access-2", token)
    }

    @Test
    fun `when there is no network, then the tokens are kept`() {
        // Arrange
        val store = FakeTokenStore(tokens("access-1", expiresIn = 0))
        val session = session(store)
        server.close()

        // Act
        assertThrows(IOException::class.java) { runBlocking { session.get() } }

        // Assert
        assertEquals("refresh-1", store.saved?.refreshToken)
    }

    @Test
    fun `when the API refused a token that has not expired, then it is refreshed once`() = runBlocking {
        // Arrange
        val session = session(FakeTokenStore(tokens("access-1")))
        enqueueTokens("access-2", "refresh-2")

        // Act
        val first = session.get(refused = "access-1")
        val second = session.get(refused = "access-1")

        // Assert
        assertEquals("access-2", first)
        assertEquals("access-2", second)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `when the user signs in, then the code is exchanged and later sessions have the tokens`() = runBlocking {
        // Arrange
        val store = FakeTokenStore()
        enqueueTokens("access-1", "refresh-1")

        // Act
        session(store).signIn("the-code", "the-verifier")
        val token = session(store).get()

        // Assert
        assertEquals("access-1", token)
        assertEquals(
            mapOf(
                "client_id" to "Android",
                "grant_type" to "authorization_code",
                "code" to "the-code",
                "code_verifier" to "the-verifier",
                "redirect_uri" to "payamax://auth/login",
            ),
            server.takeRequest().form(),
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `when the token answer is unreadable, then the error does not quote it`() {
        // Arrange
        val session = session(FakeTokenStore())
        server.enqueue(jsonResponse(200, """{"refresh_token":"secret-token"}"""))

        // Act
        val error = assertThrows(IOException::class.java) { runBlocking { session.signIn("code", "verifier") } }

        // Assert
        assertEquals(false, error.stackTraceToString().contains("secret-token"))
    }
}
