package no1.payamax.modules.payamak

import android.database.Cursor
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import no1.payamax.contracts.Contact
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakType
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamaxDatabase
import no1.payamax.db.RankedOriginEntity
import no1.payamax.model.PayamaksFilter
import no1.payamax.model.ProcessResult
import no1.payamax.services.receivedPayamak
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import kotlin.coroutines.CoroutineContext

class PayamakStoreServiceTest {

    private lateinit var database: PayamaxDatabase
    private lateinit var scope: CoroutineScope

    /** Counts calls and classifies by sender: "SPAM" is spam, anything else is usable. */
    private val engine = object : PayamakUsabilityProcessorContract {
        var calls = 0
        override fun detect(payamak: Payamak): Usability {
            calls++
            val spam = payamak.origin.title == "SPAM"
            return Usability(
                if (spam) PayamakUsabilityClass.Spam else PayamakUsabilityClass.Usable,
                UsabilityRate(if (spam) 0.1 else 0.8),
                listOf(ProcessResult("Rule", true, 0.5, ""))
            )
        }
    }

    private val rules = object : VerdictRules {
        override var rulesFingerprint: String? = "v1"
        override suspend fun ensureLoaded() {}
    }

    private val inbox = mutableListOf<Row>()

    /** How many times the messages were read, not just counted. */
    private var reads = 0

    private val smsSource = object : SmsSource {
        override fun hasPermission() = true
        override fun queryAll(): Cursor {
            reads++
            return fakeCursor(inbox.sortedByDescending { it.date })
        }
        override fun countAll(): Int = inbox.size
        override fun contactFor(address: String): Contact? = null
        override fun simFor(subId: Int): StoredSim? =
            if (subId < 0) null else StoredSim(subId, "Sim$subId", if (subId == 2) "+4915112345678" else null)
    }

    @Before
    fun setup() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PayamaxDatabase.Schema.synchronous().create(driver)
        database = PayamaxDatabase(
            driver = driver,
            PayamakEntityAdapter = PayamakEntity.Adapter(EnumColumnAdapter(), EnumColumnAdapter()),
            RankedOriginEntityAdapter = RankedOriginEntity.Adapter(EnumColumnAdapter()),
        )
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** Runs nothing until [release], then hands everything to [Dispatchers.IO]. */
    private class HeldDispatcher : CoroutineDispatcher() {
        private var held: MutableList<Pair<CoroutineContext, Runnable>>? = mutableListOf()

        @Synchronized
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            held?.add(context to block) ?: Dispatchers.IO.dispatch(context, block)
        }

        @Synchronized
        fun release() {
            held?.forEach { (context, block) -> Dispatchers.IO.dispatch(context, block) }
            held = null
        }
    }

    private fun newStore() = PayamakStoreService(smsSource, database.payamakEntityQueries, engine, rules, scope)

    private suspend fun rows(store: PayamakStoreService): List<PayamakEntity> {
        withTimeout(5_000) { store.awaitWrites() }
        return database.payamakEntityQueries.listAll().awaitAsList()
    }

    @Test
    fun `sync classifies and stores every message once`() = runBlocking {
        inbox += Row(1, 1000, "SPAM", "buy now", read = true)
        inbox += Row(2, 2000, "BANK", "code 1234", read = false)
        val store = newStore()

        store.sync()
        val stored = rows(store).associateBy { it.payamak_id }

        assertEquals(2, engine.calls)
        assertEquals(PayamakUsabilityClass.Spam, stored.getValue(1).usability_class)
        assertEquals(PayamakUsabilityClass.Usable, stored.getValue(2).usability_class)
        assertEquals(0L, stored.getValue(2).read)

        store.sync()
        assertEquals("unchanged messages are not re-classified", 2, engine.calls)
    }

    @Test
    fun `the SIM of each message is stored with it`() = runBlocking {
        inbox += Row(1, 1000, "BANK", "code 1234", read = true, subId = 2)
        inbox += Row(2, 2000, "SHOP", "sale", read = true, subId = 4)
        inbox += Row(3, 3000, "OLD", "no sim", read = true)
        val store = newStore()

        store.sync()
        val stored = rows(store).associateBy { it.payamak_id }

        assertEquals(2L, stored.getValue(1).sim_id)
        assertEquals("Sim2", stored.getValue(1).sim_name)
        assertEquals("+4915112345678", stored.getValue(1).sim_number)
        assertEquals(4L, stored.getValue(2).sim_id)
        assertEquals(null, stored.getValue(2).sim_number)
        assertEquals(null, stored.getValue(3).sim_id)
        assertEquals(StoredSim(4, "Sim4", null), store.simOf(2))
    }

    @Test
    fun `messages stored without their SIM get it on the next forced sync`() = runBlocking {
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()
        inbox[0] = inbox[0].copy(subId = 2)

        // The counts don't change, so only a forced sync (as after the phone permission) reads them.
        store.sync(force = true)

        assertEquals(1, engine.calls)
        assertEquals(2L, rows(store).single().sim_id)
    }

    @Test
    fun `when a message is stored, then its queryable text has Persian letters and spaces for ZWNJ`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "علي كريمي می\u200Cخواهد", read = true)
        val store = newStore()

        // Act
        store.sync()
        val stored = rows(store).single()

        // Assert
        assertEquals("علي كريمي می\u200Cخواهد", stored.body)
        assertEquals("علی کریمی می خواهد", stored.queryable)
    }

    private val usableFilter = PayamaksFilter(listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable))

    private suspend fun PayamakStoreService.bodiesMatching(query: String): List<String> =
        withTimeout(5_000) { conversations(usableFilter.copy(bodyQuery = query)).first() }.map { it.origin.displayable() }

    @Test
    fun `when searching stored messages, then Arabic or Persian letters and ZWNJ or space find the same message`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "علي كريمي می\u200Cخواهد", read = true)
        inbox += Row(2, 2000, "SHOP", "تخفیف ویژه", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val found = listOf("علی کریمی", "كريمي", "می خواهد", "می\u200Cخواهد").map { store.bodiesMatching(it) }

        // Assert
        found.forEach { assertEquals(listOf("BANK"), it) }
    }

    @Test
    fun `when the query has LIKE wildcards, then they are searched as plain text`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "50% off", read = true)
        inbox += Row(2, 2000, "SHOP", "500 off", read = true)
        inbox += Row(3, 3000, "SITE", "a_b", read = true)
        inbox += Row(4, 4000, "MAIL", "axb", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val percent = store.bodiesMatching("0%")
        val underscore = store.bodiesMatching("a_b")

        // Assert
        assertEquals(listOf("BANK"), percent)
        assertEquals(listOf("SITE"), underscore)
    }

    @Test
    fun `when every message is classified under the current rules, then a sync doesn't read them`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        inbox += Row(2, 2000, "SHOP", "sale", read = true)
        val store = newStore()
        store.sync()
        rows(store)
        reads = 0

        // Act
        store.sync()

        // Assert
        assertEquals(0, reads)
        assertEquals(2, engine.calls)
        assertTrue(store.syncState.value is SyncState.Done)
    }

    @Test
    fun `when the counts differ, then a sync reads the messages and classifies the new one`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()
        rows(store)
        inbox += Row(2, 2000, "SHOP", "sale", read = true)
        reads = 0

        // Act
        store.sync()

        // Assert
        assertEquals(1, reads)
        assertEquals(2, engine.calls)
        assertEquals(2, rows(store).size)
    }

    @Test
    fun `when the rules change, then a sync reads the messages even though the counts match`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()
        rows(store)
        rules.rulesFingerprint = "v2"
        reads = 0

        // Act
        store.sync()

        // Assert
        assertEquals(1, reads)
        assertEquals(2, engine.calls)
    }

    @Test
    fun `when a sync is forced, then the messages are read even though the counts match`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()
        rows(store)
        reads = 0

        // Act
        store.sync(force = true)

        // Assert
        assertEquals(1, reads)
    }

    @Test
    fun `when at most 100 messages need classifying, then no progress is reported`() = runBlocking {
        // Arrange
        repeat(100) { inbox += Row(it + 1L, it + 1L, "BANK", "message $it", read = true) }
        val store = newStore()
        val states = java.util.Collections.synchronizedList(mutableListOf<SyncState>())
        val watcher = launch(Dispatchers.Unconfined) { store.syncState.collect { states += it } }

        // Act
        store.sync()
        watcher.cancel()

        // Assert
        assertEquals(100, engine.calls)
        assertFalse(states.any { it is SyncState.Running })
    }

    @Test
    fun `when more than 100 messages need classifying, then progress is reported`() = runBlocking {
        // Arrange
        repeat(150) { inbox += Row(it + 1L, it + 1L, "BANK", "message $it", read = true) }
        val store = newStore()
        val states = java.util.Collections.synchronizedList(mutableListOf<SyncState>())
        val watcher = launch(Dispatchers.Unconfined) { store.syncState.collect { states += it } }

        // Act
        store.sync()
        watcher.cancel()

        // Assert
        assertTrue(states.any { it is SyncState.Running && it.total == 150 })
    }

    @Test
    fun `when conversations are read with a filter, then only the stored ones of its types are listed`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        inbox += Row(2, 2000, "SPAM", "buy now", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val usable = withTimeout(5_000) { store.conversations(usableFilter).first() }
        val spam = withTimeout(5_000) { store.conversations(PayamaksFilter(listOf(PayamakUsabilityClass.Spam))).first() }

        // Assert
        assertEquals(listOf("BANK"), usable.map { it.origin.displayable() })
        assertEquals(listOf("SPAM"), spam.map { it.origin.displayable() })
    }

    @Test
    fun `when a message is stored, then the conversations flow shows it without reading again`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()
        rows(store)
        val flow = store.conversations(usableFilter)
        assertEquals(1, withTimeout(5_000) { flow.first() }.size)

        // Act
        inbox += Row(2, 2000, "SHOP", "sale", read = true)
        store.sync()
        val updated = withTimeout(5_000) { flow.first { it.size == 2 } }

        // Assert
        assertEquals(listOf("SHOP", "BANK"), updated.map { it.origin.displayable() })
    }

    @Test
    fun `when a message is marked read, then the conversations flow shows it read`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = false)
        val store = newStore()
        store.sync()
        rows(store)
        val flow = store.conversations(usableFilter)
        assertFalse(withTimeout(5_000) { flow.first() }.single().latestMessage.pp.payamak.read)

        // Act
        store.markRead(listOf(1L))
        val updated = withTimeout(5_000) { flow.first { it.single().latestMessage.pp.payamak.read } }

        // Assert
        assertTrue(updated.single().latestMessage.pp.payamak.read)
    }

    @Test
    fun `when the body query is set, then it is searched in the queryable text`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "علي می\u200Cخواهد", read = true)
        inbox += Row(2, 2000, "SHOP", "تخفیف", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val found = withTimeout(5_000) { store.conversations(usableFilter.copy(bodyQuery = "علی می خواهد")).first() }

        // Assert
        assertEquals(listOf("BANK"), found.map { it.origin.displayable() })
    }

    @Test
    fun `when searching, then a conversation matches by its sender or by its last messages`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        inbox += Row(2, 2000, "SHOP", "the bank is closed", read = true)
        inbox += Row(3, 3000, "NEWS", "weather", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val found = withTimeout(5_000) { store.conversations(usableFilter, search = "bank").first() }

        // Assert
        assertEquals(listOf("SHOP", "BANK"), found.map { it.origin.displayable() })
    }

    @Test
    fun `when messages are stored, then their type is stored by name`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        inbox += Row(2, 2000, "BANK", "thanks", read = true, type = Payamak.MESSAGE_TYPE_SENT)
        val store = newStore()

        // Act
        store.sync()
        val types = rows(store).sortedBy { it.payamak_id }.map { it.type }

        // Assert
        assertEquals(listOf(PayamakType.Inbox, PayamakType.Sent), types)
    }

    @Test
    fun `usabilityOf answers from the cache after a sync`() = runBlocking {
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()

        val usability = store.usabilityOf(inbox[0].toPayamak())

        assertEquals(PayamakUsabilityClass.Usable, usability.clazz)
        assertEquals(1, engine.calls)
    }

    @Test
    fun `a new rules fingerprint makes cached verdicts stale`() = runBlocking {
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()

        rules.rulesFingerprint = "v2"
        store.usabilityOf(inbox[0].toPayamak())

        assertEquals(2, engine.calls)
        assertEquals("v2", rows(store).single().rules_fingerprint)
    }

    @Test
    fun `changed body is re-classified and read changes are stored`() = runBlocking {
        inbox += Row(1, 1000, "BANK", "code 1234", read = false)
        val store = newStore()
        store.sync()

        // Counts don't change here, so only a forced sync reads the messages again.
        inbox[0] = inbox[0].copy(read = true)
        store.sync(force = true)
        assertEquals(1, engine.calls)
        assertEquals(1L, rows(store).single().read)

        inbox[0] = inbox[0].copy(body = "another body")
        store.sync(force = true)
        assertEquals(2, engine.calls)
        assertEquals("another body", rows(store).single().body)
    }

    @Test
    fun `when a message is deleted while others are still being written, then it is removed too`() = runBlocking {
        // Arrange: message 1 is in the database, and message 2 only waits to be written.
        inbox += Row(1, 1000, "SPAM", "buy now", read = true)
        newStore().let { it.sync(); rows(it) }
        val held = HeldDispatcher()
        val store = PayamakStoreService(
            smsSource, database.payamakEntityQueries, engine, rules, CoroutineScope(scope.coroutineContext + held)
        )
        inbox += Row(2, 2000, "BANK", "code 1234", read = true)
        store.sync()

        // Act: one message on the phone and one in the database, but not the same one.
        inbox.removeAll { it.id == 1L }
        store.sync()
        held.release()

        // Assert
        assertEquals(listOf(2L), rows(store).map { it.payamak_id })
    }

    @Test
    fun `deleted messages are removed and verdicts survive a restart`() = runBlocking {
        inbox += Row(1, 1000, "SPAM", "buy now", read = true)
        inbox += Row(2, 2000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()

        inbox.removeAll { it.id == 1L }
        store.sync()
        assertEquals(listOf(2L), rows(store).map { it.payamak_id })

        // A fresh service (next app launch) reuses the stored verdicts.
        val restarted = newStore()
        restarted.sync()
        assertEquals(2, engine.calls)
        assertTrue(restarted.syncState.value is SyncState.Done)
    }

    @Test
    fun `when the app restarts and sync is skipped, then preloaded messages are not classified again`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "SPAM", "buy now", read = true)
        inbox += Row(2, 2000, "BANK", "code 1234", read = true)
        val first = newStore()
        first.sync()
        rows(first)
        val restarted = newStore()
        restarted.sync() // Skipped: every message is classified already.
        val callsBefore = engine.calls
        val spam = Payamak(1, 1000, Origin(null, "SPAM", null), "buy now", Payamak.MESSAGE_TYPE_INBOX, true)

        // Act
        restarted.preload(listOf(1L, 2L))
        val usability = restarted.usabilityOf(spam)

        // Assert
        assertEquals(PayamakUsabilityClass.Spam, usability.clazz)
        assertEquals("not classified again", callsBefore, engine.calls)
    }

    @Test
    fun `when a received message is saved, then it is stored unread with its SIM and given usability`() = runBlocking {
        // Arrange
        val payamak = receivedPayamak(7, "BANK", null, "code 1234", 1000, subId = 2)
        val usability = Usability(PayamakUsabilityClass.Important, UsabilityRate(1.0), emptyList())
        val store = newStore()

        // Act
        store.save(payamak, usability)
        val stored = rows(store).single()

        // Assert
        assertEquals(7L, stored.payamak_id)
        assertEquals("BANK", stored.origin)
        assertEquals(0L, stored.read)
        assertEquals(2L, stored.sim_id)
        assertEquals(PayamakUsabilityClass.Important, stored.usability_class)
        assertEquals("saving doesn't classify", 0, engine.calls)
    }

    @Test
    fun `when a saved message is synced or looked up, then it is not classified again`() = runBlocking {
        // Arrange
        val payamak = receivedPayamak(1, "BANK", null, "code 1234", 1000, subId = 2)
        inbox += Row(1, 1000, "BANK", "code 1234", read = false, subId = 2)
        val store = newStore()
        store.save(payamak, Usability(PayamakUsabilityClass.Important, UsabilityRate(1.0), emptyList()))

        // Act
        store.sync(force = true)
        val usability = store.usabilityOf(payamak)

        // Assert
        assertEquals(PayamakUsabilityClass.Important, usability.clazz)
        assertEquals(0, engine.calls)
    }

    private data class Row(
        val id: Long,
        val date: Long,
        val address: String,
        val body: String,
        val read: Boolean,
        val type: Int = Payamak.MESSAGE_TYPE_INBOX,
        val subId: Int = Payamak.NO_SIM,
    ) {
        fun toPayamak() = Payamak(id, date, Origin(null, address, null), body, type, read, subId)
    }

    /** Minimal in-memory [Cursor]; only what PayamakColumns / payamakFrom / sync use. */
    private fun fakeCursor(rows: List<Row>): Cursor {
        val columns = listOf("_id", "date", "address", "body", "type", "read", "sub_id")
        var position = -1
        return Proxy.newProxyInstance(
            Cursor::class.java.classLoader,
            arrayOf(Cursor::class.java)
        ) { _, method, args ->
            fun value(index: Int): Any = rows[position].let {
                when (columns[index]) {
                    "_id" -> it.id
                    "date" -> it.date
                    "address" -> it.address
                    "body" -> it.body
                    "type" -> it.type
                    "sub_id" -> it.subId
                    else -> if (it.read) 1 else 0
                }
            }
            when (method.name) {
                "getColumnIndex" -> columns.indexOf(args[0] as String)
                "getCount" -> rows.size
                "moveToNext" -> (++position < rows.size)
                "moveToFirst" -> { position = 0; rows.isNotEmpty() }
                "getString" -> value(args[0] as Int).toString()
                "getLong" -> (value(args[0] as Int) as Number).toLong()
                "getInt" -> (value(args[0] as Int) as Number).toInt()
                "isClosed" -> false
                "close" -> Unit
                else -> throw UnsupportedOperationException(method.name)
            }
        } as Cursor
    }
}
