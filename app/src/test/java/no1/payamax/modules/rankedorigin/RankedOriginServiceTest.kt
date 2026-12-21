package no1.payamax.modules.rankedorigin

import android.content.SharedPreferences
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import no1.payamax.contracts.Origin
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamaxDatabase
import no1.payamax.db.RankedOriginEntity
import no1.payamax.enums.OriginRankSource
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

class RankedOriginServiceTest {

    private lateinit var database: PayamaxDatabase
    private lateinit var service: RankedOriginService

    /** Ranking and listing don't read preferences; only sync does. */
    private val preferences = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)
    ) { _, _, _ -> null } as SharedPreferences

    @Before
    fun setup() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PayamaxDatabase.Schema.synchronous().create(driver)
        database = PayamaxDatabase(
            driver = driver,
            PayamakEntityAdapter = PayamakEntity.Adapter(EnumColumnAdapter(), EnumColumnAdapter()),
            RankedOriginEntityAdapter = RankedOriginEntity.Adapter(EnumColumnAdapter()),
        )
        service = RankedOriginService(database.rankedOriginQueries, preferences)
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
}
