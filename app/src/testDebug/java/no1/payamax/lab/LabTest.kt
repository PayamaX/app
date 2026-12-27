package no1.payamax.lab

import no1.payamax.R
import no1.payamax.api.admin.models.PayamakReportProtectedPortable
import no1.payamax.composables.CommonMenuItemProvider
import no1.payamax.composables.MenuItemProvider
import no1.payamax.contracts.CellNumber
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate
import no1.payamax.di.appModule
import no1.payamax.services.UsabilityProcessorEngine
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.koin.dsl.koinApplication
import java.util.Base64

class LabTest {
    private val requests = mutableListOf<Request>()

    /** Answers every request with [status] and [body] instead of the network. */
    private fun answering(body: String, status: Int = 200) = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Test
    fun `when a verifier is challenged, then it matches the example of RFC 7636`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", challengeOf("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun `when a login starts, then its page is asked for the code but never gets the verifier`() {
        // Arrange
        val login = LabLogin.create()

        // Act
        val url = LabAuth("https://auth.test/realms/pax/", OkHttpClient()).loginUrl(login)

        // Assert
        assertEquals("/realms/pax/protocol/openid-connect/auth", url.encodedPath)
        assertEquals("AMP", url.queryParameter("client_id"))
        assertEquals("payamax://auth/login", url.queryParameter("redirect_uri"))
        assertEquals(login.state, url.queryParameter("state"))
        assertEquals(challengeOf(login.verifier), url.queryParameter("code_challenge"))
        assertEquals(false, url.toString().contains(login.verifier))
    }

    @Test
    fun `when a code is exchanged, then its verifier is sent and the tokens are read`() {
        // Arrange
        val auth = LabAuth("https://auth.test/realms/pax", answering("""{"access_token":"a","refresh_token":"r"}"""))

        // Act
        val tokens = auth.exchange("the-code", LabLogin("state", "the-verifier"))

        // Assert
        assertEquals(LabTokens("a", "r"), tokens)
        val form = requests.single().body as FormBody
        val fields = (0 until form.size).associate { form.name(it) to form.value(it) }
        assertEquals("the-code", fields["code"])
        assertEquals("the-verifier", fields["code_verifier"])
    }

    @Test
    fun `when the admin logs out, then the website's session is ended with the refresh token`() {
        LabAuth("https://auth.test/realms/pax", answering("", status = 204)).logout("the-refresh-token")

        val request = requests.single()
        assertEquals("/realms/pax/protocol/openid-connect/logout", request.url.encodedPath)
        val form = request.body as FormBody
        val fields = (0 until form.size).associate { form.name(it) to form.value(it) }
        assertEquals(mapOf("client_id" to "AMP", "refresh_token" to "the-refresh-token"), fields)
    }

    @Test
    fun `when logging out, then a session already over is fine but any other failure is not`() {
        LabAuth("https://auth.test", answering("invalid_grant", status = 400)).logout("r")
        assertThrows(LabHttpException::class.java) { LabAuth("https://auth.test", answering("", status = 500)).logout("r") }
    }

    @Test
    fun `when a token is read, then only the ADMIN role of the Lab's own client makes an admin`() {
        assertEquals(true, isAdmin(token("""{"resource_access":{"AMP":{"roles":["ADMIN"]}}}""")))
        assertEquals(false, isAdmin(token("""{"resource_access":{"AMP":{"roles":["User"]}}}""")))
        assertEquals(false, isAdmin(token("""{"resource_access":{"AMN":{"roles":["ADMIN"]}}}""")))
        assertEquals(false, isAdmin(token("{}")))
        assertEquals(false, isAdmin("not-a-token"))
    }

    @Test
    fun `when the debug build lists its menu, then the Lab comes after the common items`() {
        val common = CommonMenuItemProvider().items.map { it.title }
        assertEquals(common + R.string.lab_title, LabMenuItemProvider().items.map { it.title })
    }

    @Test
    fun `when the debug modules are loaded, then the Lab's menu replaces the common one`() {
        val koin = koinApplication { modules(appModule, labModule) }.koin
        assertEquals(LabMenuItemProvider::class, koin.get<MenuItemProvider>()::class)
    }

    private fun token(claims: String): String =
        "header.${Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toByteArray())}.signature"

    @Test
    fun `when flagged reports are loaded, then only those are asked for, with the token`() {
        // Arrange
        val body = """{"content":[{"identifier":5,"globalId":"7d1f0c7e-0000-4000-8000-000000000001","origin":"SHOP",
            "body":"Sale","flagged":true,"state":"PENDING","detectedDiagnostics":"Useful","expectedDiagnostics":"Spam",
            "decidedDiagnostics":null,"created":"1798227589.946162705"}],
            "page":{"size":50,"number":2,"totalElements":101,"totalPages":3}}"""

        // Act
        val page = LabReportsApi("https://api.test:1443", answering(body)).flagged(page = 2, accessToken = "token")

        // Assert
        val request = requests.single()
        assertEquals("/v1/protected/payamak-reports", request.url.encodedPath)
        assertEquals("true", request.url.queryParameter("flagged"))
        assertEquals("2", request.url.queryParameter("page"))
        assertEquals("50", request.url.queryParameter("size"))
        assertEquals(listOf("id,desc"), request.url.queryParameterValues("sort"))
        assertEquals("Bearer token", request.header("Authorization"))
        assertEquals("AND#1", request.header("client"))
        assertEquals("SHOP", page.content.single().origin)
        assertEquals(PayamakReportProtectedPortable.ExpectedDiagnostics.Spam, page.content.single().expectedDiagnostics)
        assertEquals(3L, page.page.totalPages)
    }

    @Test
    fun `when the server refuses or fails, then the status and its answer are kept`() {
        for (status in listOf(401, 403, 500)) {
            val api = LabReportsApi("https://api.test", answering("no", status))
            val error = assertThrows(LabHttpException::class.java) { api.flagged(0, "token") }
            assertEquals(status, error.status)
            assertEquals("HTTP $status no", error.message)
        }
    }

    @Test
    fun `when a report is read, then its origin is a number or a title and a missing body is empty`() {
        // Act
        val number = PayamakReportProtectedPortable(origin = "+989121234567", body = "Hi").toPayamak()
        val title = PayamakReportProtectedPortable(origin = "SHOP", body = null).toPayamak()

        // Assert
        assertEquals(CellNumber(98, 9121234567), number.origin.number)
        assertNull(number.origin.title)
        assertEquals("SHOP", title.origin.title)
        assertEquals("", title.body)
    }

    @Test
    fun `when rules run on a report, then every rule is listed and the reviewer outweighs the reporter`() {
        // Arrange
        val engine = UsabilityProcessorEngine(listOf(rule("spam", 0.0), rule("silent", null)))
        val report = PayamakReportProtectedPortable(
            origin = "SHOP",
            expectedDiagnostics = PayamakReportProtectedPortable.ExpectedDiagnostics.Useful,
            decidedDiagnostics = PayamakReportProtectedPortable.DecidedDiagnostics.Spam,
        )

        // Act
        val result = runRules(report, engine) { false }
        val undecided = runRules(report.copy(decidedDiagnostics = null), engine) { false }

        // Assert
        assertEquals(listOf("spam" to 0.0, "silent" to null), result.usability.processResults.map { it.name to it.rate })
        assertEquals(PayamakUsabilityClass.Spam, result.usability.clazz)
        assertEquals(true, result.matchesHuman)
        assertEquals(PayamakUsabilityClass.Usable, undecided.humanClass)
        assertEquals(false, undecided.matchesHuman)
    }

    private fun rule(ruleKey: String, rate: Double?) = object : PayamakUsabilityRuleContract {
        override val key = ruleKey
        override val nameRes = 0
        override fun guess(payamak: Payamak) = rate?.let(::UsabilityRate)
    }
}
