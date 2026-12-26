package no1.payamax.lab

import no1.payamax.api.models.PayamakReportProtectedPortable
import no1.payamax.contracts.CellNumber
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate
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
        assertEquals("Bearer token", request.header("Authorization"))
        assertEquals("AND#1", request.header("client"))
        assertEquals("SHOP", page.content.single().origin)
        assertEquals(PayamakReportProtectedPortable.ExpectedDiagnostics.Spam, page.content.single().expectedDiagnostics)
        assertEquals(3L, page.page.totalPages)
    }

    @Test
    fun `when the server refuses, then the status is kept`() {
        val api = LabReportsApi("https://api.test", answering("no", status = 403))
        val error = assertThrows(LabHttpException::class.java) { api.flagged(0, "token") }
        assertEquals(403, error.status)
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
