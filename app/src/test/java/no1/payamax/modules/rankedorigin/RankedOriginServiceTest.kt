package no1.payamax.modules.rankedorigin

import android.content.SharedPreferences
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import no1.payamax.contracts.Origin
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamaxDatabase
import no1.payamax.db.RankedOriginEntity
import no1.payamax.enums.OriginRankSource
import no1.payamax.modules.auth.AccessTokens
import no1.payamax.modules.auth.FakeAccessTokens
import no1.payamax.modules.auth.jsonResponse
import no1.payamax.utils.Jinstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy

class RankedOriginServiceTest {

    private lateinit var database: PayamaxDatabase
    private lateinit var service: RankedOriginService

    /** The instant of the last sync, as the service stores it. */
    private var lastSynced: String? = null

    private val editor: SharedPreferences.Editor = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java)
    ) { proxy, method, args ->
        if (method.name == "putString") lastSynced = args[1] as String
        if (method.returnType == SharedPreferences.Editor::class.java) proxy else null
    } as SharedPreferences.Editor

    private val preferences = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)
    ) { _, method, args ->
        when (method.name) {
            "getString" -> lastSynced ?: args[1]
            "edit" -> editor
            else -> null
        }
    } as SharedPreferences

    /** Stands for the API. */
    private val server = MockWebServer()

    private fun service(accessTokens: AccessTokens) =
        RankedOriginService(database.rankedOriginQueries, preferences, accessTokens, server.url("/").toString())

    @After
    fun tearDown() = server.close()

    @Before
    fun setup() {
        server.start()
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PayamaxDatabase.Schema.synchronous().create(driver)
        database = PayamaxDatabase(
            driver = driver,
            PayamakEntityAdapter = PayamakEntity.Adapter(EnumColumnAdapter(), EnumColumnAdapter()),
            RankedOriginEntityAdapter = RankedOriginEntity.Adapter(EnumColumnAdapter()),
        )
        service = service(FakeAccessTokens())
    }

    private suspend fun serverRanked(origin: String, rank: Double) =
        database.rankedOriginQueries.upsert(origin, rank, OriginRankSource.PayamaX, 1, 0, "global-$origin")

    @Test
    fun `when the user ranked senders, then only theirs are listed, newest first`() = runBlocking {
        // Arrange
        serverRanked("SHOP", 0.0)
        service.upsert(Origin(null, "BANK", null), 1.0, OriginRankSource.User)
        Thread.sleep(5)
        service.upsert(Origin(null, "NEWS", null), 0.0, OriginRankSource.User)

        // Act
        val listed = service.userItemsFlow().first()

        // Assert
        assertEquals(listOf("NEWS", "BANK"), listed.map { it.origin })
    }

    @Test
    fun `when a user ranking is removed, then it is gone and the others stay`() = runBlocking {
        // Arrange
        serverRanked("SHOP", 0.0)
        service.upsert(Origin(null, "BANK", null), 1.0, OriginRankSource.User)
        service.upsert(Origin(null, "NEWS", null), 0.0, OriginRankSource.User)
        val bank = service.userItemsFlow().first().single { it.origin == "BANK" }

        // Act
        service.remove(bank.id)

        // Assert
        assertEquals(listOf("NEWS"), service.userItemsFlow().first().map { it.origin })
        assertEquals(setOf("SHOP", "NEWS"), service.cachedEntries().map { it.origin }.toSet())
    }

    @Test
    fun `when both the user and PayamaX ranked senders, then each source is counted on its own`() = runBlocking {
        // Arrange
        serverRanked("SHOP", 0.0)
        serverRanked("ADS", 0.0)
        service.upsert(Origin(null, "BANK", null), 1.0, OriginRankSource.User)

        // Act
        val byUser = service.countFlow(OriginRankSource.User).first()
        val byPax = service.countFlow(OriginRankSource.PayamaX).first()

        // Assert
        assertEquals(1L, byUser)
        assertEquals(2L, byPax)
    }

    @Test
    fun `when the rankings were never synced, then there is no last update time`() = runBlocking {
        // Act
        val lastUpdate = service.lastSyncedFlow().first()

        // Assert
        assertNull(lastUpdate)
    }

    @Test
    fun `when an earlier run synced, then its time is the last update time`() = runBlocking {
        // Arrange
        lastSynced = "1700000000.000000000"

        // Act
        val lastUpdate = service.lastSyncedFlow().first()

        // Assert
        assertEquals(Jinstant.ofEpochSecond(1700000000), lastUpdate)
    }

    @Test
    fun `when a sync finds nothing new, then the last update time still moves`() = runBlocking {
        // Arrange
        lastSynced = "1700000000.000000000"
        val before = service.lastSyncedFlow().first()
        server.enqueue(jsonResponse(200, "[]"))

        // Act
        service.sync()

        // Assert
        assertEquals(true, service.lastSyncedFlow().first()!! > before!!)
    }

    private val onePage = """[{"globalId":"00000000-0000-0000-0000-000000000001","identifier":1,"origin":"NEWSHOP",""" +
        """"rank":0.1,"position":1,"updated":"20261201.000000"}]"""

    @Test
    fun `when the user is signed in, then the sync sends the access token and stores what changed`() = runBlocking {
        // Arrange
        server.enqueue(jsonResponse(200, onePage))
        server.enqueue(jsonResponse(200, "[]"))

        // Act
        service(FakeAccessTokens("token")).sync()

        // Assert
        assertEquals(listOf("NEWSHOP"), service.cachedEntries().map { it.origin })
        assertNotNull(lastSynced)
        repeat(2) {
            val request = server.takeRequest()
            assertEquals("Bearer token", request.headers["Authorization"])
            assertEquals("AND#1", request.headers["client"])
        }
    }

    @Test
    fun `when nobody is signed in and the API requires it, then the sync ends quietly and changes nothing`() = runBlocking {
        // Arrange
        serverRanked("SHOP", 0.0)
        server.enqueue(jsonResponse(401, ""))

        // Act
        service(FakeAccessTokens(token = null)).sync()

        // Assert
        assertEquals(listOf("SHOP"), service.cachedEntries().map { it.origin })
        assertNull(lastSynced)
        assertEquals(1, server.requestCount)
        assertNull(server.takeRequest().headers["Authorization"])
    }

    @Test
    fun `when nobody is signed in and the API does not require it, then the sync still works`() = runBlocking {
        // Arrange
        server.enqueue(jsonResponse(200, onePage))
        server.enqueue(jsonResponse(200, "[]"))

        // Act
        service(FakeAccessTokens(token = null)).sync()

        // Assert
        assertEquals(listOf("NEWSHOP"), service.cachedEntries().map { it.origin })
        assertNotNull(lastSynced)
    }

    @Test
    fun `when the token cannot be refreshed without a network, then the sync fails and is not marked done`() {
        // Arrange
        val service = service(FakeAccessTokens(failure = IOException("offline")))

        // Act
        assertThrows(IOException::class.java) { runBlocking { service.sync() } }

        // Assert
        assertNull(lastSynced)
        assertEquals(0, server.requestCount)
    }
}
