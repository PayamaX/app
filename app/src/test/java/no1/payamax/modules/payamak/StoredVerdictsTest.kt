package no1.payamax.modules.payamak

import android.database.Cursor
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import no1.payamax.contracts.Contact
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamaxDatabase
import no1.payamax.db.RankedOriginEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Listing from stored verdicts: looking a batch up, and processing what has no verdict yet. */
class StoredVerdictsTest {

    private val calls = AtomicInteger()
    private val engine = object : PayamakUsabilityProcessorContract {
        override fun detect(payamak: Payamak): Usability {
            calls.incrementAndGet()
            check(payamak.origin.title != "BROKEN")
            val spam = payamak.origin.title == "SPAM"
            return Usability(
                if (spam) PayamakUsabilityClass.Spam else PayamakUsabilityClass.Usable,
                UsabilityRate(if (spam) 0.1 else 0.8),
                emptyList()
            )
        }
    }

    private val rules = object : VerdictRules {
        override var rulesFingerprint: String? = "v1"
        override suspend fun ensureLoaded() {}
    }

    private val smsSource = object : SmsSource {
        override fun hasPermission() = false
        override fun queryAll(): Cursor? = null
        override fun contactFor(address: String): Contact? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val database = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).let { driver ->
        PayamaxDatabase.Schema.synchronous().create(driver)
        PayamaxDatabase(
            driver = driver,
            PayamakEntityAdapter = PayamakEntity.Adapter(EnumColumnAdapter(), EnumColumnAdapter()),
            RankedOriginEntityAdapter = RankedOriginEntity.Adapter(EnumColumnAdapter()),
        )
    }

    private fun newStore() = PayamakStoreService(smsSource, database.payamakEntityQueries, engine, rules, scope)

    private fun payamak(id: Long, sender: String) = Payamak(id, id * 1000, Origin(null, sender, null), "body $id")

    private suspend fun PayamakStoreService.process(payamaks: List<Payamak>) = withTimeout(5_000) {
        val before = verdictRevision.value
        enqueueUnprocessed(payamaks)
        verdictRevision.first { it > before }
        awaitWrites()
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `when messages have no verdict, then the lookup reports them without classifying`() = runBlocking {
        // Arrange
        val batch = listOf(payamak(1, "SPAM"), payamak(2, "BANK"))

        // Act
        val stored = newStore().storedVerdicts(batch)

        // Assert
        assertEquals(batch, stored.unprocessed)
        assertEquals(0, calls.get())
    }

    @Test
    fun `when queued messages were classified, then a restarted store reads their verdicts from the database`() = runBlocking {
        // Arrange
        val batch = listOf(payamak(1, "SPAM"), payamak(2, "BANK"), payamak(3, "SPAM"))
        newStore().process(batch)

        // Act
        val stored = newStore().storedVerdicts(batch + payamak(4, "BANK"))

        // Assert
        assertEquals(listOf(4L), stored.unprocessed.map { it.id })
        assertEquals(1, stored.countOf(listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable)))
        assertEquals(2, stored.countOf(listOf(PayamakUsabilityClass.Spam, PayamakUsabilityClass.Unknown)))
        assertEquals(3, calls.get())
    }

    @Test
    fun `when verdicts are of older rules, then their messages count as unprocessed`() = runBlocking {
        // Arrange
        val batch = listOf(payamak(1, "BANK"))
        val store = newStore()
        store.process(batch)

        // Act
        rules.rulesFingerprint = "v2"
        val stored = store.storedVerdicts(batch)

        // Assert
        assertEquals(batch, stored.unprocessed)
    }

    @Test
    fun `when the engine fails on a message, then it is unknown and does not block the rest`() = runBlocking {
        // Arrange
        val batch = listOf(payamak(1, "BROKEN"), payamak(2, "BANK"))
        val store = newStore()

        // Act
        store.process(batch)

        // Assert
        val stored = store.storedVerdicts(batch)
        assertEquals(PayamakUsabilityClass.Unknown, stored.verdicts.getValue(1).clazz)
        assertEquals(PayamakUsabilityClass.Usable, stored.verdicts.getValue(2).clazz)
    }
}
