package no1.payamax.modules.report

import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamaxDatabase
import no1.payamax.db.RankedOriginEntity
import no1.payamax.enums.OriginRankSource
import no1.payamax.model.ProcessResult
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.modules.auth.AccessTokens
import no1.payamax.modules.auth.FakeAccessTokens
import no1.payamax.modules.auth.jsonResponse
import no1.payamax.modules.rankedorigin.RankedOriginContract
import no1.payamax.services.UsabilityProcessorEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.UUID

class PayamakReportServiceTest {

    private lateinit var database: PayamaxDatabase
    private val rankedOriginContract = object : RankedOriginContract {
        val upserted = mutableListOf<Triple<Origin, Double, OriginRankSource>>()
        override fun itemsFlow() = flowOf(emptyList<RankedOriginEntity>())
        override suspend fun cachedItems() = emptyList<no1.payamax.api.models.RankedOriginPublicPortable>()
        override suspend fun cachedEntries() = emptyList<RankedOriginEntity>()
        override suspend fun upsert(origin: Origin, rank: Double, source: OriginRankSource) {
            upserted.add(Triple(origin, rank, source))
        }
        override suspend fun sync() {}
        override fun userItemsFlow() = flowOf(emptyList<RankedOriginEntity>())
        override fun countFlow(source: OriginRankSource) = flowOf(0L)
        override fun lastSyncedFlow() = flowOf(null)
        override suspend fun remove(id: Long) {}
    }
    private val engine = UsabilityProcessorEngine(emptyList())

    /** Stands for the API, so that tests send nothing to a real one. */
    private val server = MockWebServer()

    private fun service(accessTokens: AccessTokens = FakeAccessTokens()) = PayamakReportService(
        reportQueries = database.payamakReportQueries,
        rankedOriginContract = rankedOriginContract,
        engine = engine,
        accessTokens = accessTokens,
        apiUrl = server.url("/").toString(),
    )

    private fun spam(id: Long) = PayamakReportSubmissionItem(
        message = ReviewableProcessedPayamak(
            pp = ProcessedPayamakModel(
                id,
                Payamak(id = id, received = 1732111222000L, origin = Origin(null, "Spammer", null), body = "Buy $id"),
                Usability(PayamakUsabilityClass.Spam, UsabilityRate(0.1), emptyList()),
            ),
            selected = true,
        ),
        userOpinion = PayamakUsabilityClass.Spam,
        userComment = "Spam report",
    )

    private suspend fun PayamakReportService.submit(vararg items: PayamakReportSubmissionItem) = submitBatchReport(
        items = items.toList(),
        allowAllSpamInfo = true,
        usableInfoSharingOption = UsableInfoSharingOption.PARTIAL,
    )

    private fun idempotencyKey(request: RecordedRequest): UUID = UUID.fromString(request.headers["idempotency"])

    private fun savedReports() = database.payamakReportQueries.list().executeAsList()

    @After
    fun tearDown() = server.close()

    @Before
    fun setup() {
        server.start()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.headers["Authorization"]) {
                "Bearer token" -> jsonResponse(200, "")
                else -> jsonResponse(401, "")
            }
        }
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PayamaxDatabase.Schema.synchronous().create(driver)
        database = PayamaxDatabase(
            driver = driver,
            PayamakEntityAdapter = PayamakEntity.Adapter(EnumColumnAdapter(), EnumColumnAdapter()),
            RankedOriginEntityAdapter = RankedOriginEntity.Adapter(EnumColumnAdapter()),
        )
    }

    @Test
    fun `when a useful message is shared partially, then its body is left out`() = runBlocking {
        // Arrange
        val service = service()

        val payamak = Payamak(
            id = 1L,
            received = 1732111222000L,
            origin = Origin(null, "TestSender", null),
            body = "Secret verification code: 12345"
        )
        val usability = Usability(
            clazz = PayamakUsabilityClass.Usable,
            rate = UsabilityRate(0.8),
            processResults = listOf(ProcessResult("TestRule", true, 0.8, "Matched"))
        )
        val message = ReviewableProcessedPayamak(
            pp = ProcessedPayamakModel(1L, payamak, usability),
            selected = true
        )

        val item = PayamakReportSubmissionItem(
            message = message,
            userOpinion = PayamakUsabilityClass.Usable,
            userComment = "A useful message"
        )

        // Act
        val result = service.submitBatchReport(
            items = listOf(item),
            allowAllSpamInfo = true,
            usableInfoSharingOption = UsableInfoSharingOption.PARTIAL
        )

        // Assert
        val records = database.payamakReportQueries.list().executeAsList()
        assertEquals(1, records.size)
        val record = records.first()
        assertEquals("TestSender", record.origin)
        assertNull("Body must be null when partial usable sharing is selected", record.body)
        assertNotNull("SHA-512 must be present", record.sha512)
        assertTrue(record.sha512!!.length == 128)
        assertEquals("Useful", record.expected_diagnostics)
        assertEquals("A useful message", record.reporter_comment)
        assertEquals(1L, record.payamak_id)

        val saved = service.savedReportsByPayamakId()
        assertEquals("A useful message", saved[1L]?.userComment)
        assertEquals(PayamakUsabilityClass.Usable, saved[1L]?.userOpinion)
    }

    @Test
    fun `when all spam info may be shared, then the body of spam is stored`() = runBlocking {
        // Arrange
        val service = service()

        val payamak = Payamak(
            id = 2L,
            received = 1732111222000L,
            origin = Origin(null, "Spammer", null),
            body = "Buy lottery tickets now!"
        )
        val usability = Usability(
            clazz = PayamakUsabilityClass.Spam,
            rate = UsabilityRate(0.1),
            processResults = listOf()
        )
        val message = ReviewableProcessedPayamak(
            pp = ProcessedPayamakModel(2L, payamak, usability),
            selected = true
        )

        val item = PayamakReportSubmissionItem(
            message = message,
            userOpinion = PayamakUsabilityClass.Spam,
            userComment = "Spam report"
        )

        // Act
        service.submitBatchReport(
            items = listOf(item),
            allowAllSpamInfo = true,
            usableInfoSharingOption = UsableInfoSharingOption.PARTIAL
        )

        // Assert
        val records = database.payamakReportQueries.list().executeAsList()
        assertEquals(1, records.size)
        val record = records.first()
        assertEquals("Buy lottery tickets now!", record.body)
        assertNotNull(record.sha512)
        assertEquals("Spam", record.expected_diagnostics)
        assertEquals(2L, record.payamak_id)
    }

    @Test
    fun `when a message is reported twice, then the latest report is reloaded`() = runBlocking {
        // Arrange
        val service = service()
        val payamak = Payamak(
            id = 5L,
            received = 1732111222000L,
            origin = Origin(null, "Sender", null),
            body = "Hello"
        )
        val usability = Usability(
            clazz = PayamakUsabilityClass.Spam,
            rate = UsabilityRate(0.2),
            processResults = emptyList()
        )
        val message = ReviewableProcessedPayamak(
            pp = ProcessedPayamakModel(5L, payamak, usability),
            selected = true
        )

        // Act
        service.submitBatchReport(
            items = listOf(PayamakReportSubmissionItem(message, PayamakUsabilityClass.Spam, "first")),
            allowAllSpamInfo = false,
            usableInfoSharingOption = UsableInfoSharingOption.PARTIAL
        )
        service.submitBatchReport(
            items = listOf(PayamakReportSubmissionItem(message, PayamakUsabilityClass.Important, "second")),
            allowAllSpamInfo = false,
            usableInfoSharingOption = UsableInfoSharingOption.PARTIAL
        )

        val saved = service.savedReportsByPayamakId()

        // Assert
        assertEquals(1, saved.size)
        assertEquals("second", saved[5L]?.userComment)
        assertEquals(PayamakUsabilityClass.Important, saved[5L]?.userOpinion)
    }

    @Test
    fun `when the user is signed in, then the report is sent with the access token and the client`() = runBlocking {
        // Arrange
        val service = service()

        // Act
        val result = service.submit(spam(1))

        // Assert
        assertEquals(ReportSubmissionResult.Success(1), result)
        assertEquals(1L, savedReports().single().synced)
        val request = server.takeRequest()
        assertEquals("/v1/public/payamak-report", request.url.encodedPath)
        assertEquals("Bearer token", request.headers["Authorization"])
        assertEquals("AND#1", request.headers["client"])
    }

    @Test
    fun `when nobody is signed in, then nothing is saved, ranked or sent`() = runBlocking {
        // Arrange
        val service = service(FakeAccessTokens(token = null))

        // Act
        val result = service.submit(spam(1))

        // Assert
        assertEquals(ReportSubmissionResult.SignInRequired, result)
        assertEquals(0, savedReports().size)
        assertEquals(0, rankedOriginContract.upserted.size)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `when the API refuses the token, then the report is sent again with a refreshed one`() = runBlocking {
        // Arrange
        val service = service(FakeAccessTokens(token = "stale", refreshedToken = "token"))

        // Act
        val result = service.submit(spam(1))

        // Assert
        assertEquals(ReportSubmissionResult.Success(1), result)
        assertEquals(1L, savedReports().single().synced)
        assertEquals(2, server.requestCount)
        val keys = List(2) { idempotencyKey(server.takeRequest()) }
        assertEquals("A repeated call must have the same key", keys[0], keys[1])
    }

    @Test
    fun `when the session turns out to be over, then the report resumed after sign-in is saved once`() = runBlocking {
        // Arrange
        val accessTokens = FakeAccessTokens(token = "stale", refreshedToken = null)
        val service = service(accessTokens)

        // Act
        val refused = service.submit(spam(1))
        val savedBeforeSignIn = savedReports().size
        accessTokens.token = "token"
        val resumed = service.submit(spam(1))

        // Assert
        assertEquals(ReportSubmissionResult.SignInRequired, refused)
        assertEquals(0, savedBeforeSignIn)
        assertEquals(ReportSubmissionResult.Success(1), resumed)
        assertEquals(1L, savedReports().single().synced)
    }

    @Test
    fun `when the token cannot be refreshed without a network, then the report is saved on the device`() = runBlocking {
        // Arrange
        val service = service(FakeAccessTokens(failure = IOException("offline")))

        // Act
        val result = service.submit(spam(1))

        // Assert
        assertTrue(result is ReportSubmissionResult.SavedLocallyOnly)
        assertEquals(0L, savedReports().single().synced)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `when a report takes several calls, then each call has its own idempotency key`() = runBlocking {
        // Arrange
        val service = service()
        val items = Array(101) { spam(it + 1L) }

        // Act
        val result = service.submit(*items)

        // Assert
        assertEquals(ReportSubmissionResult.Success(101), result)
        assertEquals(2, server.requestCount)
        val keys = List(2) { idempotencyKey(server.takeRequest()) }
        assertNotEquals(keys[0], keys[1])
    }
}
