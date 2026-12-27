package no1.payamax.modules.payamak

import android.provider.Telephony
import android.util.Log
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import no1.payamax.contracts.PayamakType
import no1.payamax.model.ConversationId
import no1.payamax.model.Conversation
import no1.payamax.model.PayamaksFilter
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.sendStatusOf
import no1.payamax.model.conversationIdOf
import no1.payamax.model.conversationsOf
import no1.payamax.model.resolveConversations
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.db.PayamakEntity
import no1.payamax.utils.SimCard
import no1.payamax.utils.toQueryable
import no1.payamax.db.PayamakEntityQueries
import no1.payamax.model.ProcessResult
import no1.payamax.services.PayamakColumns
import no1.payamax.utils.originOf
import no1.payamax.utils.payamakFrom

/**
 * Stores every SMS together with its verdict in the local `PayamakEntity` table, so messages are
 * classified once instead of on every display. The table is the only copy; nothing is kept in memory.
 *
 * - [sync] walks the whole SMS provider (run at startup and whenever the message list resumes),
 *   classifying only new or changed messages and dropping deleted ones.
 * - [save] stores a message that was already classified, such as one that just arrived.
 * - [add] classifies and stores a message PaX has sent.
 *
 * The screens only read the table. Changes made in PaX, such as deleting, go to both.
 *
 * Each message is also stored with its conversation. A number that came without a country code
 * joins the conversation of the same number with one, see [resolveConversations]; this is looked at
 * again whenever messages were written, but a message never leaves a conversation with a country code.
 *
 * A verdict is valid while the message's sender, date, type and body are unchanged. Re-ranking a sender
 * or updating the app doesn't change the verdicts of messages stored before.
 */
class PayamakStoreService(
	private val payamakSource: PayamakSource,
	private val queries: PayamakEntityQueries,
	private val engine: PayamakUsabilityProcessorContract,
	private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : PayamakStoreContract {

	private val writes = Channel<PayamakStoreWriteAction>(Channel.UNLIMITED)
	private val pendingWrites = MutableStateFlow(0)
	private val syncMutex = Mutex()
	private val gson = Gson()
	private val processResultsType = object : TypeToken<List<ProcessResult>>() {}.type

	/** Done once messages stored before conversations were have theirs. */
	private val conversationsReady = CompletableDeferred<Unit>()

	/** Whether numbers without a country code are still to be matched, see [resolveNumbers]. */
	@Volatile
	private var resolvePending = false

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    override val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

	init {
		scope.launch { writeLoop() }
	}

	override suspend fun add(payamak: Payamak) = withContext(Dispatchers.IO) {
		store(payamak, engine.detect(payamak))
	}

	override fun save(payamak: Payamak, usability: Usability) {
		// Classified without all rules, so not worth keeping; the next sync classifies and stores it.
		store(payamak, usability)
	}

	/** Looks the SIMs up again, as after the phone permission was granted, and stores them anew. */
	override fun refreshSims() {
		scope.launch {
			payamakSource.refreshSims()
			// Every message may get its SIM now, so look at all of them.
			sync(force = true)
		}
	}

	/** Starts [sync] in the background; does nothing if one is already running. */
	override fun startSync(force: Boolean) {
		scope.launch { sync(force) }
	}

	/** Waits until the writes queued so far are in the database. */
	internal suspend fun awaitWrites() {
		if (pendingWrites.value == 0) return
		val done = CompletableDeferred<Unit>()
		enqueue(PayamakStoreWriteAction.Flush(done))
		done.await()
	}

	/**
	 * Brings the table in line with the SMS provider. Returns immediately if a sync is running.
	 *
	 * Unless [force] is set, nothing is read when every message on the phone is already stored, as far
	 * as the counts tell. Progress is only reported for a forced sync or once more than
	 * [PROGRESS_MIN_UNCLASSIFIED] messages need classifying.
	 */
	suspend fun sync(force: Boolean = false) {
		if (!syncMutex.tryLock()) return
		try {
			if (!payamakSource.hasPermission()) return
			val startedAt = System.currentTimeMillis()

			// Messages still to be written or deleted would make the counts and the rows wrong.
			awaitWrites()
			val onPhone = payamakSource.countAll() ?: return
			val stored = queries.count().awaitAsOne()
			if (!force && stored == onPhone.toLong()) {
				Log.d(TAG, "sync skipped: all $onPhone messages are stored")
				_syncState.value = SyncState.Done(onPhone, 0, 0, System.currentTimeMillis() - startedAt, System.currentTimeMillis())
				return
			}
			var showProgress = force || onPhone - stored > PROGRESS_MIN_UNCLASSIFIED
			val rows = queries.listAll().awaitAsList().associateBy { it.payamak_id }
			val keepsRead = !payamakSource.canChange()

            val seen = HashSet<Long>()
            var classified = 0
            var total = 0
            payamakSource.queryAll()?.use { cursor ->
                val columns = PayamakColumns(cursor)
                total = cursor.count
                if (showProgress) _syncState.value = SyncState.Running(0, total)
                var index = 0
                // Received messages come last: how they are classified depends on what was sent, as stored here.
                for (received in listOf(false, true)) {
                    if (received) awaitWrites()
                    cursor.moveToPosition(-1)
                    while (cursor.moveToNext()) {
                        if ((cursor.getInt(columns.typeIndex) == Payamak.MESSAGE_TYPE_INBOX) != received) continue
                        currentCoroutineContext().ensureActive()
                        val payamak = payamakFrom(cursor, columns, contact = null)
                        val status = columns.statusIndex.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) }.orNullIfNone()
                        seen += payamak.id
                        val row = rows[payamak.id]
                        val storedSim = row?.sim()
                        if (row != null && row.isCopyOf(payamak)) {
                            val readOnlyHere = keepsRead && row.read != 0L
                            if ((row.read != 0L) != payamak.read && !readOnlyHere) {
                                enqueue(PayamakStoreWriteAction.UpdateRead(payamak.id, payamak.read))
                            }
                            if (row.status?.toInt() != status) {
                                enqueue(PayamakStoreWriteAction.UpdateStatus(payamak.id, status))
                            }
                            // Messages stored before their SIM was kept, or whose SIM became better known, get it now.
                            val sim = payamakSource.simFor(payamak.subId)?.completedBy(storedSim)
                            if (sim != null && storedSim != sim) {
                                enqueue(PayamakStoreWriteAction.UpdateSim(payamak.id, sim))
                            }
                        } else {
                            val address = cursor.getString(columns.addressIndex) ?: ""
                            val contact = payamakSource.contactFor(address)
                            val withContact = payamak.copy(origin = payamak.origin.copy(contact = contact))
                            store(withContact, engine.detect(withContact), storedSim, status)
                            classified++
                        }
                        index++
                        if (!showProgress && classified > PROGRESS_MIN_UNCLASSIFIED) showProgress = true
                        if (index % PROGRESS_STEP == 0) {
                            if (showProgress) _syncState.value = SyncState.Running(index, total)
                        }
                    }
                }
            }

			val removed = rows.keys.filter { it !in seen }
			for (id in removed) enqueue(PayamakStoreWriteAction.Delete(id))

            val duration = System.currentTimeMillis() - startedAt
            Log.d(TAG, "sync: total=$total classified=$classified removed=${removed.size} in ${duration}ms")
            _syncState.value = SyncState.Done(total, classified, removed.size, duration, System.currentTimeMillis())
        } catch (e: SecurityException) {
            Log.w(TAG, "sync skipped: no SMS permission", e)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "sync failed", e)
            _syncState.value = SyncState.Idle
        } finally {
            syncMutex.unlock()
            if (resolvePending) enqueue(PayamakStoreWriteAction.ResolveNumbers)
        }
    }

	/**
	 * The conversations passing [filter], newest first. Read from the table and read again whenever
	 * it changes.
	 */
	override fun conversations(filter: PayamaksFilter): Flow<List<Conversation>> {
		val newest = queries.latestPerConversation().asFlow().onStart { conversationsReady.await() }.map { query ->
			val startedAt = System.currentTimeMillis()
			val rows = query.awaitAsList()
			val queriedAt = System.currentTimeMillis()
			val processed = rows.mapNotNull { it.toProcessed() }
			val processedAt = System.currentTimeMillis()
			val keys = rows.associate { it.payamak_id to it.conversation_key }
			conversationsOf(processed) { keys.getValue(it.id) }.also {
				Log.d(TAG, "conversations: ${rows.size} rows, query ${queriedAt - startedAt} ms, " +
					"read ${processedAt - queriedAt} ms, group ${System.currentTimeMillis() - processedAt} ms")
			}
		}
		return combine(newest, conversationsContaining(filter.bodyQuery)) { conversations, bodyKeys ->
			conversations.filter { filter.accepts(it, bodyKeys) }
		}.flowOn(Dispatchers.IO)
	}

	/** Keys of the conversations with a message whose queryable text contains [query]; empty when it is blank. */
	private fun conversationsContaining(query: String): Flow<Set<String>> {
		val normalized = query.trim().toQueryable()
		if (normalized.isEmpty()) return flowOf(emptySet())
		return queries.conversationsContaining(normalized.escapeLike()).asFlow().map { it.awaitAsList().toHashSet() }
	}

	/** The stored message with its verdict; null if the row can't be read. */
	private fun PayamakEntity.toProcessed(): ProcessedPayamakModel? = try {
		val parsed = originOf(origin, contact = null)
		val contact = if (parsed.number != null) payamakSource.contactFor(origin) else null
		val payamak = Payamak(
			payamak_id, received, parsed.copy(contact = contact), body,
			type.code, read != 0L, sim_id?.toInt() ?: Payamak.NO_SIM, origin,
		)
		ProcessedPayamakModel(payamak_id, payamak, usability())
	} catch (e: Exception) {
		Log.w(TAG, "Skipping unreadable message $payamak_id", e)
		null
	}

	private fun List<PayamakEntity>.toReviewable(): List<ReviewableProcessedPayamak> = mapNotNull { row ->
		row.toProcessed()?.let {
			ReviewableProcessedPayamak(it, false, sendStatusOf(it.payamak.type, row.status?.toInt()), row.sim())
		}
	}

	override suspend fun messages(key: String, count: Int, skip: Int): List<ReviewableProcessedPayamak> = withContext(Dispatchers.IO) {
		queries.messagesInConversation(key, count.toLong(), skip.toLong()).awaitAsList().toReviewable()
	}

	override suspend fun messagesSince(key: String, time: Long): List<ReviewableProcessedPayamak> = withContext(Dispatchers.IO) {
		queries.messagesInConversationSince(key, time).awaitAsList().toReviewable()
	}

	override fun changes(): Flow<Unit> = queries.count().asFlow().map { }.conflate()

	override suspend fun findConversation(key: String): ConversationId = withContext(Dispatchers.IO) {
		conversationsReady.await()
		val known = queries.conversationsWithCountryCode().awaitAsList()
			.map { ConversationId(it.conversation_key, it.country_code?.toInt()) }
		val own = conversationIdOf(key)
		known.find { it.key == key }
			?: ConversationId(key, null).takeIf { queries.idsInConversation(key).awaitAsList().isNotEmpty() }
			?: resolveConversations(if (own.countryCode == null) mapOf(own.key to emptyList()) else emptyMap(), known)[own.key]
			?: own
	}

	override fun markRead(ids: Collection<Long>) {
		if (ids.isEmpty()) return
		for (id in ids) enqueue(PayamakStoreWriteAction.UpdateRead(id, true))
		scope.launch { payamakSource.markRead(ids) }
	}

	override suspend fun markConversationRead(key: String) =
		markRead(withContext(Dispatchers.IO) { queries.unreadInConversation(key).awaitAsList() })

	override suspend fun setDeliveryStatus(id: Long, status: Int) = withContext(Dispatchers.IO) {
		payamakSource.setStatus(id, status)
		enqueue(PayamakStoreWriteAction.UpdateStatus(id, status.orNullIfNone()))
		awaitWrites()
	}

	override suspend fun delete(ids: Collection<Long>): Int = withContext(Dispatchers.IO) {
		val deleted = payamakSource.delete(ids)
		if (deleted > 0) {
			for (id in ids) enqueue(PayamakStoreWriteAction.Delete(id))
			awaitWrites()
		}
		deleted
	}

	override suspend fun deleteConversations(keys: Collection<String>): Int = withContext(Dispatchers.IO) {
		delete(keys.flatMap { queries.idsInConversation(it).awaitAsList() })
	}

	/** This delivery status as it is stored: null for a message that has none. */
	private fun Int?.orNullIfNone(): Int? = takeIf { it != Telephony.Sms.STATUS_NONE }

	/** Gives messages stored before conversations were their own ones; [resolveNumbers] then joins them. */
	private suspend fun fillInConversations() {
		val origins = queries.originsWithoutConversation().awaitAsList()
		if (origins.isEmpty()) return
		queries.transaction {
			for (origin in origins) {
				val id = conversationIdOf(origin)
				if (id.key.isNotEmpty()) queries.setConversationOfOrigin(id.key, id.countryCode?.toLong(), origin)
			}
			queries.separateMessagesWithoutOrigin()
		}
	}

	/** Moves numbers without a country code to the conversations [resolveConversations] finds for them. */
	private suspend fun resolveNumbers() {
		val unresolved = queries.numbersWithoutCountryCode().awaitAsList()
			.groupBy({ it.conversation_key }, { it.sim_number })
		if (unresolved.isEmpty()) return
		val known = queries.conversationsWithCountryCode().awaitAsList()
			.map { ConversationId(it.conversation_key, it.country_code?.toInt()) }
		val resolved = resolveConversations(unresolved, known)
		if (resolved.isEmpty()) return
		queries.transaction {
			for ((number, id) in resolved) queries.setCountryCode(id.key, id.countryCode?.toLong(), number)
		}
	}

	/**
	 * Matches numbers once nothing more is to be written: a sync writes the newest messages first,
	 * and a number must not get its SIM's country code while the conversation it belongs to is on its way.
	 */
	private suspend fun resolveNumbersWhenWritten(written: Int) {
		resolvePending = true
		if (syncMutex.isLocked || pendingWrites.value > written) return
		resolvePending = false
		try {
			resolveNumbers()
		} catch (e: kotlinx.coroutines.CancellationException) {
			throw e
		} catch (e: Exception) {
			Log.e(TAG, "Failed to match numbers without a country code", e)
		}
	}

	/** [this] in the conversation it is stored in already, unless its sender has changed. */
	private suspend fun PayamakEntity.keepingConversation(): PayamakEntity {
		val stored = queries.conversationOfMessage(payamak_id).awaitAsOneOrNull() ?: return this
		// Not compared as text: the same address may be stored in the form used before exact ones were kept.
		if (conversationIdOf(stored.origin) != conversationIdOf(origin)) return this
		return copy(conversation_key = stored.conversation_key, country_code = stored.country_code)
	}

	/** Queues [payamak] to be written. [storedSim] is the SIM already stored with it, if any. */
	private fun store(payamak: Payamak, usability: Usability, storedSim: SimCard? = null, status: Int? = null) {
		// Keep the SIM already stored when this copy of the message doesn't say which it was.
		val sim = payamakSource.simFor(payamak.subId)?.completedBy(storedSim) ?: storedSim
		val conversationId = conversationIdOf(payamak)
		enqueue(
			PayamakStoreWriteAction.Upsert(
				PayamakEntity(
					payamak_id = payamak.id,
					origin = payamak.address,
					body = payamak.body,
					received = payamak.received,
					type = PayamakType.of(payamak.type),
					read = if (payamak.read) 1L else 0L,
					usability_class = usability.clazz,
					rate = usability.rate.probability,
					process_results = gson.toJson(usability.processResults),
					processed_at = System.currentTimeMillis(),
					status = status?.toLong(),
					sim_id = sim?.id?.toLong(),
					sim_name = sim?.name,
					sim_number = sim?.number,
					sim_operator = sim?.operator,
					queryable = payamak.body.toQueryable(),
					conversation_key = conversationId.key,
					country_code = conversationId.countryCode?.toLong(),
				)
			)
		)
	}

	private fun enqueue(write: PayamakStoreWriteAction) {
		pendingWrites.update { it + 1 }
		writes.trySend(write)
	}

	/** Whether this is [payamak] as it is now. Its SIM and read state don't matter for the verdict. */
	private fun PayamakEntity.isCopyOf(payamak: Payamak): Boolean =
		received == payamak.received && type == PayamakType.of(payamak.type) &&
			origin == payamak.address && body == payamak.body

	private fun PayamakEntity.usability(): Usability {
		val results: List<ProcessResult> = gson.fromJson(process_results, processResultsType) ?: emptyList()
		return Usability(usability_class, UsabilityRate(rate.coerceIn(0.0, 1.0)), results)
	}

	private fun PayamakEntity.sim(): SimCard? =
		sim_id?.let { SimCard(it.toInt(), sim_name, sim_number, sim_operator) }

	/** Applies queued writes in batched transactions on the IO dispatcher. */
	private suspend fun writeLoop() {
		try {
			fillInConversations()
			resolveNumbersWhenWritten(written = 0)
		} catch (e: kotlinx.coroutines.CancellationException) {
			throw e
		} catch (e: Exception) {
			Log.e(TAG, "Failed to fill in conversations", e)
		} finally {
			conversationsReady.complete(Unit)
		}
		for (first in writes) {
			val batch = mutableListOf(first)
			while (batch.size < WRITE_BATCH_SIZE) {
				batch += writes.tryReceive().getOrNull() ?: break
			}
			try {
				queries.transaction {
					for (write in batch) {
						when (write) {
							is PayamakStoreWriteAction.Upsert -> queries.upsert(write.entity.keepingConversation())
							is PayamakStoreWriteAction.UpdateRead -> queries.updateRead(if (write.read) 1L else 0L, write.id)
							is PayamakStoreWriteAction.UpdateSim -> queries.updateSim(
								write.sim?.id?.toLong(), write.sim?.name, write.sim?.number, write.sim?.operator, write.id
							)
							is PayamakStoreWriteAction.UpdateStatus -> queries.updateStatus(write.status?.toLong(), write.id)
							is PayamakStoreWriteAction.Delete -> queries.deleteById(write.id)
							PayamakStoreWriteAction.ResolveNumbers, is PayamakStoreWriteAction.Flush -> Unit // Done below.
						}
					}
				}
				resolveNumbersWhenWritten(written = batch.size)
			} catch (e: Exception) {
				Log.e(TAG, "Failed to persist ${batch.size} verdicts", e)
			} finally {
				pendingWrites.update { it - batch.size }
				batch.forEach { (it as? PayamakStoreWriteAction.Flush)?.done?.complete(Unit) }
			}
		}
	}

	private companion object {
		const val TAG = "PayamakStore"
		const val WRITE_BATCH_SIZE = 500
		const val PROGRESS_STEP = 50

		/** Fewer unclassified messages than this are classified without showing progress. */
		const val PROGRESS_MIN_UNCLASSIFIED = 100
	}
}

/** [this] for a SQL LIKE pattern with `\` as the escape character. */
internal fun String.escapeLike(): String =
	replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
