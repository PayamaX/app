package no1.payamax.modules.payamak

import android.content.ContextWrapper
import android.database.Cursor
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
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
import no1.payamax.model.ConversationId
import no1.payamax.model.conversationIdOf
import no1.payamax.model.PayamaksFilter
import no1.payamax.model.SmsSendStatus
import no1.payamax.services.ConversionalUsabilityProcessor
import no1.payamax.utils.SimCard
import no1.payamax.utils.originOf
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
        override var isLoaded = true
        override suspend fun ensureLoaded() {}
    }

    private val inbox = mutableListOf<Row>()

    /** How many times the messages were read, not just counted. */
    private var reads = 0

    /** Only the default SMS app may delete messages. */
    private var isDefaultApp = true

    /** Whether Android still tells the operators of the SIMs. */
    private var simsInPhone = true

    private val smsSource = object : SmsSource {
        override fun hasPermission() = true
        override fun queryAll(): Cursor {
            reads++
            return fakeCursor(inbox.sortedByDescending { it.date })
        }
        override fun countAll(): Int = inbox.size
        override fun markRead(ids: Collection<Long>) = inbox.replaceAll { if (it.id in ids) it.copy(read = true) else it }
        override fun setStatus(id: Long, status: Int) = inbox.replaceAll { if (it.id == id) it.copy(status = status) else it }
        override fun delete(ids: Collection<Long>): Int {
            if (!isDefaultApp) return 0
            return inbox.count { it.id in ids }.also { inbox.removeAll { it.id in ids } }
        }
        override fun contactFor(address: String): Contact? = null
        override fun simFor(subId: Int): SimCard? =
            if (subId < 0) null else SimCard(subId, "Sim$subId", if (subId == 2) "+4915112345678" else null, "Operator$subId".takeIf { simsInPhone })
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
    fun `when messages are synced twice, then each is classified and stored once`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "SPAM", "buy now", read = true)
        inbox += Row(2, 2000, "BANK", "code 1234", read = false)
        val store = newStore()

        // Act
        store.sync()
        val stored = rows(store).associateBy { it.payamak_id }
        val callsAfterFirst = engine.calls
        store.sync()

        // Assert
        assertEquals(2, callsAfterFirst)
        assertEquals(PayamakUsabilityClass.Spam, stored.getValue(1).usability_class)
        assertEquals(PayamakUsabilityClass.Usable, stored.getValue(2).usability_class)
        assertEquals(0L, stored.getValue(2).read)
        assertEquals("unchanged messages are not re-classified", 2, engine.calls)
    }

    @Test
    fun `when messages are synced, then the SIM of each is stored with it`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true, subId = 2)
        inbox += Row(2, 2000, "SHOP", "sale", read = true, subId = 4)
        inbox += Row(3, 3000, "OLD", "no sim", read = true)
        val store = newStore()

        // Act
        store.sync()

        // Assert
        val stored = rows(store).associateBy { it.payamak_id }
        assertEquals(2L, stored.getValue(1).sim_id)
        assertEquals("Sim2", stored.getValue(1).sim_name)
        assertEquals("Operator2", stored.getValue(1).sim_operator)
        assertEquals("+4915112345678", stored.getValue(1).sim_number)
        assertEquals(4L, stored.getValue(2).sim_id)
        assertEquals(null, stored.getValue(2).sim_number)
        assertEquals(null, stored.getValue(3).sim_id)
        assertEquals("Operator4", stored.getValue(2).sim_operator)
    }

    @Test
    fun `when a message was stored without its SIM, then the next forced sync adds it`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()
        inbox[0] = inbox[0].copy(subId = 2)

        // Act
        // The counts don't change, so only a forced sync (as after the phone permission) reads them.
        store.sync(force = true)

        // Assert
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
    fun `when every message is stored, then a sync doesn't read them`() = runBlocking {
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
        assertFalse(withTimeout(5_000) { flow.first() }.single().lastPayamak.pp.payamak.read)

        // Act
        store.markRead(listOf(1L))
        val updated = withTimeout(5_000) { flow.first { it.single().lastPayamak.pp.payamak.read } }

        // Assert
        assertTrue(updated.single().lastPayamak.pp.payamak.read)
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
    fun `when searching, then a conversation matches by its sender or by its messages`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = true)
        inbox += Row(2, 2000, "SHOP", "the bank is closed", read = true)
        inbox += Row(3, 3000, "NEWS", "weather", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val found = withTimeout(5_000) { store.conversations(usableFilter.copy(bodyQuery = "bank", incomingPayamakOriginatorQuery = "bank")).first() }

        // Assert
        assertEquals(listOf("SHOP", "BANK"), found.map { it.origin.displayable() })
    }

    @Test
    fun `when only an older message has the text, then its conversation is found once with its newest message`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "invoice 12", read = true)
        inbox += Row(2, 2000, "BANK", "invoice 13", read = true)
        inbox += Row(3, 3000, "BANK", "ok", read = true)
        inbox += Row(4, 4000, "SHOP", "sale", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val found = withTimeout(5_000) { store.conversations(usableFilter.copy(bodyQuery = "invoice")).first() }

        // Assert
        assertEquals(listOf(3L), found.map { it.lastPayamak.pp.id })
    }

    @Test
    fun `when a conversation is read, then its messages come from the database, newest first and in pages`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "first", read = true)
        inbox += Row(2, 2000, "BANK", "second", read = true, subId = 2)
        inbox += Row(3, 3000, "BANK", "a draft", read = true, type = 3)
        inbox += Row(4, 4000, "SHOP", "sale", read = true)
        val store = newStore()
        store.sync()
        rows(store)
        reads = 0

        // Act
        val newest = store.messages("bank", count = 1)
        val older = store.messages("bank", count = 10, skip = 1)
        val since = store.messagesSince("bank", time = 1000)

        // Assert
        assertEquals(listOf("second"), newest.map { it.pp.payamak.body })
        assertEquals(SimCard(2, "Sim2", "+4915112345678", "Operator2"), newest.single().sim)
        assertEquals(listOf(1L), older.map { it.pp.id })
        assertEquals(listOf(2L, 1L), since.map { it.pp.id })
        assertEquals("the phone's messages are not read", 0, reads)
    }

    @Test
    fun `when a sent message is added and its delivery reported, then its conversation shows it delivered`() = runBlocking {
        // Arrange
        inbox += sentRow(5, "09123456789")
        val sent = inbox[0].toPayamak()
        val store = newStore()
        val key = store.findConversation(conversationIdOf("09123456789").key).key

        // Act
        store.add(sent.copy(origin = originOf("09123456789", null)))
        rows(store)
        val before = store.messages(key, 10).single().sendStatus
        store.setDeliveryStatus(5, 0)
        val after = store.messages(key, 10).single().sendStatus

        // Assert
        assertEquals(SmsSendStatus.SENT, before)
        assertEquals(SmsSendStatus.DELIVERED, after)
        assertEquals("the phone's copy has it too", 0, inbox.single().status)
    }

    @Test
    fun `when the phone has a delivery status the database lacks, then a sync stores it`() = runBlocking {
        // Arrange
        inbox += sentRow(1, "09123456789")
        val store = newStore()
        store.sync()
        rows(store)
        inbox[0] = inbox[0].copy(status = 0)

        // Act
        store.sync(force = true)

        // Assert
        assertEquals(0L, rows(store).single().status)
        assertEquals(1, engine.calls)
    }

    @Test
    fun `when a conversation is opened, then its messages are read here and on the phone`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "first", read = false)
        inbox += Row(2, 2000, "SHOP", "sale", read = false)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        store.markConversationRead("bank")
        val stored = rows(store).associate { it.payamak_id to it.read }
        withTimeout(5_000) { while (!inbox[0].read) yield() }

        // Assert
        assertEquals(mapOf(1L to 1L, 2L to 0L), stored)
        assertEquals(listOf(true, false), inbox.map { it.read })
    }

    @Test
    fun `when a conversation is deleted, then its messages are gone here and on the phone`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "first", read = true)
        inbox += Row(2, 2000, "BANK", "second", read = true)
        inbox += Row(3, 3000, "SHOP", "sale", read = true)
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val deleted = store.deleteConversations(listOf("bank"))

        // Assert
        assertEquals(2, deleted)
        assertEquals(listOf(3L), rows(store).map { it.payamak_id })
        assertEquals(listOf(3L), inbox.map { it.id })
    }

    @Test
    fun `when the phone refuses to delete, then the messages are kept here too`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "first", read = true)
        val store = newStore()
        store.sync()
        rows(store)
        isDefaultApp = false

        // Act
        val deleted = store.delete(listOf(1L))

        // Assert
        assertEquals(0, deleted)
        assertEquals(1, rows(store).size)
    }

    @Test
    fun `when messages are imported, then sent ones are stored before received ones are classified`() = runBlocking {
        // Arrange
        inbox += sentRow(1, "09123456789")
        inbox += receivedRow(2, "+989123456789")
        val rule = ConversionalUsabilityProcessor(ContextWrapper(null), database.payamakEntityQueries)
        var writtenTo: Boolean? = null
        val asking = object : PayamakUsabilityProcessorContract {
            override fun detect(payamak: Payamak): Usability {
                if (!payamak.isOutgoing) writtenTo = rule.guess(payamak) != null
                return Usability(PayamakUsabilityClass.Usable, UsabilityRate(1.0), emptyList())
            }
        }

        // Act
        PayamakStoreService(smsSource, database.payamakEntityQueries, asking, rules, scope).sync()

        // Assert
        assertEquals(true, writtenTo)
    }

    @Test
    fun `when a message was classified before the rules were loaded, then it is not saved`() = runBlocking {
        // Arrange
        val payamak = Row(1, 1000, "BANK", "code 1234", read = true).toPayamak()
        val store = newStore()
        rules.isLoaded = false

        // Act
        store.save(payamak, engine.detect(payamak))

        // Assert
        assertEquals(0, rows(store).size)
    }

    @Test
    fun `when a message changes, then a new read state is only stored but a new body is classified again`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "BANK", "code 1234", read = false)
        val store = newStore()
        store.sync()

        // Act
        // Counts don't change here, so only a forced sync reads the messages again.
        inbox[0] = inbox[0].copy(read = true)
        store.sync(force = true)
        val callsAfterRead = engine.calls
        val rowAfterRead = rows(store).single()
        inbox[0] = inbox[0].copy(body = "another body")
        store.sync(force = true)

        // Assert
        assertEquals(1, callsAfterRead)
        assertEquals(1L, rowAfterRead.read)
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
        val secondSync = launch(start = CoroutineStart.UNDISPATCHED) { store.sync() } // Waits for the writes.
        held.release()
        secondSync.join()

        // Assert
        assertEquals(listOf(2L), rows(store).map { it.payamak_id })
    }

    @Test
    fun `when a message is deleted and the app restarted, then its row is gone and the other verdicts are reused`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "SPAM", "buy now", read = true)
        inbox += Row(2, 2000, "BANK", "code 1234", read = true)
        val store = newStore()
        store.sync()

        // Act
        inbox.removeAll { it.id == 1L }
        store.sync()
        val idsAfterDeletion = rows(store).map { it.payamak_id }
        // A fresh service (next app launch) reuses the stored verdicts.
        val restarted = newStore()
        restarted.sync()

        // Assert
        assertEquals(listOf(2L), idsAfterDeletion)
        assertEquals(2, engine.calls)
        assertTrue(restarted.syncState.value is SyncState.Done)
    }

    @Test
    fun `when the app restarts and sync is skipped, then stored messages are not classified again`() = runBlocking {
        // Arrange
        inbox += Row(1, 1000, "SPAM", "buy now", read = true)
        inbox += Row(2, 2000, "BANK", "code 1234", read = true)
        val first = newStore()
        first.sync()
        rows(first)
        val restarted = newStore()
        restarted.sync() // Skipped: every message is classified already.
        val callsBefore = engine.calls

        // Act
        val usability = restarted.messages("spam", 1).single().pp.usability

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
    fun `when a saved message is synced and shown, then it is not classified again`() = runBlocking {
        // Arrange
        val payamak = receivedPayamak(1, "BANK", null, "code 1234", 1000, subId = 2)
        inbox += Row(1, 1000, "BANK", "code 1234", read = false, subId = 2)
        val store = newStore()
        store.save(payamak, Usability(PayamakUsabilityClass.Important, UsabilityRate(1.0), emptyList()))

        // Act
        store.sync(force = true)
        val usability = store.messages("bank", 1).single().pp.usability

        // Assert
        assertEquals(PayamakUsabilityClass.Important, usability.clazz)
        assertEquals(0, engine.calls)
    }

    /** Conversation key and country code of each stored message, by id. */
    private suspend fun conversationsById(store: PayamakStoreService): Map<Long, Pair<String, Long?>> =
        rows(store).associate { it.payamak_id to (it.conversation_key to it.country_code) }

    private fun sentRow(id: Long, address: String, subId: Int = Payamak.NO_SIM) =
        Row(id, id, address, "sent $id", read = true, type = Payamak.MESSAGE_TYPE_SENT, subId = subId)

    private fun receivedRow(id: Long, address: String, subId: Int = Payamak.NO_SIM) =
        Row(id, id, address, "received $id", read = true, subId = subId)

    @Test
    fun `when one conversation has the number with a country code, then a message without one joins it`() = runBlocking {
        // Arrange: written first, and through a German SIM, which doesn't matter.
        inbox += sentRow(2, "09123456789", subId = 2)
        inbox += receivedRow(1, "+989123456789")
        val store = newStore()

        // Act
        store.sync()
        val conversations = conversationsById(store)
        val origins = rows(store).associate { it.payamak_id to it.origin }

        // Assert
        assertEquals(mapOf(1L to ("989123456789" to 98L), 2L to ("989123456789" to 98L)), conversations)
        assertEquals("the origin is kept as it came", "09123456789", origins[2])
    }

    @Test
    fun `when several conversations have the number, then a message without a country code stays apart`() = runBlocking {
        // Arrange
        inbox += receivedRow(1, "+989123456789")
        inbox += receivedRow(2, "+499123456789")
        inbox += sentRow(3, "09123456789", subId = 2)
        val store = newStore()

        // Act
        store.sync()

        // Assert
        assertEquals("9123456789" to null, conversationsById(store)[3])
    }

    @Test
    fun `when no conversation has the number, then the country code of its SIM's number is used`() = runBlocking {
        // Arrange: SIM 2 has a German number, the number of SIM 4 isn't known.
        inbox += sentRow(1, "01701234567", subId = 2)
        inbox += sentRow(2, "01707654321", subId = 4)
        val store = newStore()

        // Act
        store.sync()

        // Assert
        assertEquals(mapOf(1L to ("491701234567" to 49L), 2L to ("1707654321" to null)), conversationsById(store))
    }

    @Test
    fun `when the number arrives with a country code later, then the conversation without one gets it`() = runBlocking {
        // Arrange
        inbox += sentRow(1, "09123456789")
        val store = newStore()
        store.sync()
        assertEquals("9123456789" to null, conversationsById(store)[1])

        // Act
        store.save(
            receivedPayamak(2, "+989123456789", null, "hi", 2, subId = 4),
            Usability(PayamakUsabilityClass.Usable, UsabilityRate(1.0), emptyList())
        )

        // Assert
        assertEquals(mapOf(1L to ("989123456789" to 98L), 2L to ("989123456789" to 98L)), conversationsById(store))
    }

    @Test
    fun `when messages are classified again, then they stay in their conversation`() = runBlocking {
        // Arrange: joined while there was only one such number.
        inbox += receivedRow(1, "+989123456789")
        inbox += sentRow(2, "09123456789")
        val store = newStore()
        store.sync()
        rows(store)
        inbox += receivedRow(3, "+499123456789")
        store.sync()
        rows(store)

        // Act
        inbox.replaceAll { if (it.id == 2L) it.copy(body = "another body") else it }
        store.sync(force = true)

        // Assert
        assertEquals("another body", rows(store).single { it.payamak_id == 2L }.body)
        assertEquals("989123456789" to 98L, conversationsById(store)[2])
    }

    @Test
    fun `when messages were stored before conversations were, then they get one at the next start`() = runBlocking {
        // Arrange
        inbox += receivedRow(1, "+989123456789")
        inbox += sentRow(2, "09123456789")
        inbox += receivedRow(3, "BANK")
        val old = newStore()
        old.sync()
        for (row in rows(old)) database.payamakEntityQueries.upsert(row.copy(conversation_key = "", country_code = null))

        // Act
        val conversations = withTimeout(5_000) { newStore().conversations(usableFilter).first() }

        // Assert
        assertEquals(listOf("bank", "989123456789"), conversations.map { it.key })
    }

    @Test
    fun `when conversations have similar numbers, then each contains only its own messages`() = runBlocking {
        // Arrange
        inbox += receivedRow(1, "+989123456789")
        inbox += receivedRow(2, "+499123456789")
        inbox += sentRow(3, "09123456789")
        val store = newStore()
        store.sync()
        rows(store)
        val idsOf: suspend (ConversationId) -> List<Long> = { id -> store.messages(id.key, 10).map { it.pp.id } }

        // Act
        val iranian = store.findConversation("989123456789")
        val german = store.findConversation("499123456789")
        val unknown = store.findConversation("9123456789")

        // Assert
        assertEquals(listOf(1L), idsOf(iranian))
        assertEquals(listOf(2L), idsOf(german))
        assertEquals(listOf(3L), idsOf(unknown))
    }

    @Test
    fun `when a conversation is opened by an address without a country code, then it is found`() = runBlocking {
        // Arrange
        inbox += receivedRow(1, "+989123456789")
        val store = newStore()
        store.sync()
        rows(store)

        // Act
        val conversation = store.findConversation(conversationIdOf("0912 345 6789").key)

        // Assert
        assertEquals("989123456789", conversation.key)
        assertEquals(listOf(1L), store.messages(conversation.key, 10).map { it.pp.id })
    }

    @Test
    fun `when messages are stored, then their addresses are kept exactly as they came`() = runBlocking {
        // Arrange
        val addresses = listOf("09123456789", "0912 345 6789", "989123456789", "00989123456789", "+98 912-345-6789", "Bank Melli")
        addresses.forEachIndexed { index, address -> inbox += receivedRow(index + 1L, address) }
        val store = newStore()

        // Act
        store.sync()
        store.save(
            receivedPayamak(7, "0935 111 2233", null, "hi", 7, subId = 4),
            Usability(PayamakUsabilityClass.Usable, UsabilityRate(1.0), emptyList())
        )

        // Assert
        assertEquals(addresses + "0935 111 2233", rows(store).sortedBy { it.payamak_id }.map { it.origin })
        assertEquals(setOf("989123456789"), conversationsById(store).filterKeys { it <= 5 }.values.map { it.first }.toSet())
    }

    @Test
    fun `when a message was stored with a normalized address, then a sync corrects it and it stays in its conversation`() = runBlocking {
        // Arrange: joined to +98 before +49 had the same number, and stored by an older version since.
        inbox += receivedRow(1, "+989123456789")
        inbox += receivedRow(2, "+499123456789")
        inbox += sentRow(3, "09123456789")
        val old = newStore()
        old.sync()
        val row = rows(old).single { it.payamak_id == 3L }
        database.payamakEntityQueries.upsert(
            row.copy(origin = "9123456789", conversation_key = "989123456789", country_code = 98)
        )
        val store = newStore()

        // Act
        store.sync(force = true)

        // Assert
        assertEquals("09123456789", rows(store).single { it.payamak_id == 3L }.origin)
        assertEquals("989123456789" to 98L, conversationsById(store)[3])
    }

    @Test
    fun `when a SIM is no longer in the phone, then its stored operator is kept`() = runBlocking {
        // Arrange
        inbox += receivedRow(1, "BANK", subId = 4)
        val store = newStore()
        store.sync()
        rows(store)
        simsInPhone = false

        // Act
        store.sync(force = true)
        val afterSync = rows(store).single().sim_operator
        inbox[0] = inbox[0].copy(body = "another body")
        store.sync(force = true)

        // Assert
        assertEquals("Operator4", afterSync)
        assertEquals("another body", rows(store).single().body)
        assertEquals("Operator4", rows(store).single().sim_operator)
    }

    private data class Row(
        val id: Long,
        val date: Long,
        val address: String,
        val body: String,
        val read: Boolean,
        val type: Int = Payamak.MESSAGE_TYPE_INBOX,
        val subId: Int = Payamak.NO_SIM,
        val status: Int = -1,
    ) {
        fun toPayamak() = Payamak(id, date, Origin(null, address, null), body, type, read, subId)
    }

    /** Minimal in-memory [Cursor]; only what PayamakColumns / payamakFrom / sync use. */
    private fun fakeCursor(rows: List<Row>): Cursor {
        val columns = listOf("_id", "date", "address", "body", "type", "read", "sub_id", "status")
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
                    "status" -> it.status
                    else -> if (it.read) 1 else 0
                }
            }
            when (method.name) {
                "getColumnIndex" -> columns.indexOf(args[0] as String)
                "getCount" -> rows.size
                "moveToNext" -> (++position < rows.size)
                "moveToPosition" -> { position = args[0] as Int; position in rows.indices }
                "isNull" -> false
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
