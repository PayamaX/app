package no1.payamax.modules.payamak

import android.util.Log
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import no1.payamax.contracts.PayamakType
import no1.payamax.model.ConversationId
import no1.payamax.model.PayamakThread
import no1.payamax.model.PayamaksFilter
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.conversationIdOf
import no1.payamax.model.conversationsOf
import no1.payamax.model.ownConversationOf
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
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.db.PayamakEntity
import no1.payamax.utils.toQueryable
import no1.payamax.db.PayamakEntityQueries
import no1.payamax.model.ProcessResult
import no1.payamax.services.PayamakColumns
import no1.payamax.utils.originOf
import no1.payamax.utils.payamakFrom
import java.util.concurrent.ConcurrentHashMap

/**
 * Stores every SMS together with its verdict in the local `PayamakEntity` table, so messages are
 * classified once instead of on every display.
 *
 * - [sync] walks the whole SMS provider (run at startup and whenever the message list resumes),
 *   classifying only new, changed or stale messages and dropping deleted ones.
 * - [save] stores a message that was already classified, such as one that just arrived.
 * - [usabilityOf] answers from the cache when the verdict is still valid and otherwise runs the engine
 *   and saves the result, so every screen benefits even before [sync] finishes.
 * - [storedVerdicts] only reads what is stored and never runs the engine; lists use it and hand
 *   the messages without a verdict to [enqueueUnprocessed].
 *
 * Each message is also stored with its conversation. A number that came without a country code
 * joins the conversation of the same number with one, see [resolveConversations]; this is looked at
 * again whenever messages were written, but a message never leaves a conversation with a country code.
 *
 * A verdict is valid while the message's sender, date, type and body are unchanged and it was
 * computed under the current [VerdictRules.rulesFingerprint] (for RankedOriginProcessor: the ranked
 * origins plus the app version). Re-ranking a sender therefore invalidates cached verdicts.
 */
class PayamakStoreService(
	private val smsSource: SmsSource,
	private val queries: PayamakEntityQueries,
	private val engine: PayamakUsabilityProcessorContract,
	private val rules: VerdictRules,
	private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : PayamakStoreContract {

	private val cache = ConcurrentHashMap<Long, CachedVerdict>()
	private val writes = Channel<PayamakStoreWriteAction>(Channel.UNLIMITED)
	private val processQueue = Channel<List<Payamak>>(Channel.UNLIMITED)
	private val pendingWrites = java.util.concurrent.atomic.AtomicInteger(0)
	private val syncMutex = Mutex()
	private val loadMutex = Mutex()
	private val gson = Gson()
	private val processResultsType = object : TypeToken<List<ProcessResult>>() {}.type

	@Volatile
	private var cacheLoaded = false

	/** Done once messages stored before conversations were have theirs. */
	private val conversationsReady = CompletableDeferred<Unit>()

	/** Whether numbers without a country code are still to be matched, see [resolveNumbers]. */
	@Volatile
	private var resolvePending = false

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    override val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

	private val _verdictRevision = MutableStateFlow(0L)

	/** Changes whenever new verdicts may be available from [storedVerdicts]. */
	val verdictRevision: StateFlow<Long> = _verdictRevision.asStateFlow()

	init {
		scope.launch { writeLoop() }
		scope.launch { processLoop() }
	}

	/**
	 * Looks the messages up in the local database without classifying any of them. Until the first
	 * [sync] has read the whole table into memory, only the rows asked for are queried.
	 */
	suspend fun storedVerdicts(payamaks: List<Payamak>): StoredVerdicts = withContext(Dispatchers.IO) {
		if (rules.rulesFingerprint == null) rules.ensureLoaded()
		val fingerprint = rules.rulesFingerprint
		if (!cacheLoaded) {
			payamaks.map { it.id }.filterNot { cache.containsKey(it) }.chunked(LOOKUP_CHUNK_SIZE).forEach { ids ->
				cacheRows(queries.listByIds(ids).awaitAsList())
			}
		}
		val verdicts = HashMap<Long, Usability>()
		val unprocessed = mutableListOf<Payamak>()
		for (payamak in payamaks) {
			val cached = cache[payamak.id]
			if (cached != null && cached.fingerprint == fingerprint && cached.matches(payamak)) {
				verdicts[payamak.id] = cached.usability
			} else {
				unprocessed += payamak
			}
		}
		StoredVerdicts(verdicts, unprocessed)
	}

	/**
	 * Reads the stored verdicts of the messages with [ids] into memory, so that [usabilityOf] finds them
	 * instead of classifying those messages again. Needed when [sync] was skipped and so never read
	 * the table.
	 */
	override suspend fun preload(ids: Collection<Long>) = withContext(Dispatchers.IO) {
		if (rules.rulesFingerprint == null) rules.ensureLoaded()
		if (cacheLoaded) return@withContext
		ids.filterNot { cache.containsKey(it) }.chunked(LOOKUP_CHUNK_SIZE).forEach { chunk ->
			cacheRows(queries.listByIds(chunk).awaitAsList())
		}
	}

	/** Classifies and stores the messages in the background; [verdictRevision] changes when done. */
	fun enqueueUnprocessed(payamaks: List<Payamak>) {
		if (payamaks.isNotEmpty()) processQueue.trySend(payamaks)
	}

	private suspend fun processLoop() {
		for (batch in processQueue) {
			try {
				if (rules.rulesFingerprint == null) rules.ensureLoaded()
				for (payamak in batch) processQueued(payamak)
				if (rules.rulesFingerprint != null) _verdictRevision.update { it + 1 }
			} catch (e: kotlinx.coroutines.CancellationException) {
				throw e
			} catch (e: Exception) {
				Log.e(TAG, "Failed to process ${batch.size} queued messages", e)
			}
		}
	}

	private fun processQueued(payamak: Payamak) {
		try {
			usabilityOf(payamak)
		} catch (e: Exception) {
			Log.e(TAG, "Failed to classify message ${payamak.id}", e)
			// Kept in memory only: the message is listed as unknown now and retried on next launch.
			val fingerprint = rules.rulesFingerprint ?: return
			val unknown = Usability(PayamakUsabilityClass.Unknown, UsabilityRate(0.0), emptyList())
			cache[payamak.id] = verdictOf(payamak, unknown, fingerprint, smsSource.simFor(payamak.subId))
		}
	}

	override fun save(payamak: Payamak, usability: Usability) {
		// Without the rules' fingerprint the verdict can't be checked later; the next sync stores it.
		val fingerprint = rules.rulesFingerprint ?: return
		if (payamak.id > 0) store(payamak, usability, fingerprint)
	}

	override fun usabilityOf(payamak: Payamak): Usability {
		val fingerprint = rules.rulesFingerprint
		val cacheable = fingerprint != null && payamak.id > 0
		if (cacheable) {
			val cached = cache[payamak.id]
			if (cached != null && cached.fingerprint == fingerprint && cached.matches(payamak)) {
				return cached.usability
			}
		}
		val usability = engine.detect(payamak)
		if (cacheable) store(payamak, usability, fingerprint)
		return usability
	}

	/** Looks the SIMs up again, as after the phone permission was granted, and stores them anew. */
	override fun refreshSims() {
		scope.launch {
			smsSource.refreshSims()
			// Every message may get its SIM now, so look at all of them.
			sync(force = true)
		}
	}

	/** Starts [sync] in the background; does nothing if one is already running. */
	override fun startSync(force: Boolean) {
		scope.launch { sync(force) }
	}

	/** Waits until queued writes are in the database (for tests). */
	internal suspend fun awaitWrites() {
		while (pendingWrites.get() > 0) kotlinx.coroutines.yield()
	}

	/**
	 * Brings the table in line with the SMS provider. Returns immediately if a sync is running.
	 *
	 * Unless [force] is set, nothing is read when every message on the phone is already stored
	 * under the current rules, as far as the counts tell, and no write is waiting. Progress is only reported for a forced
	 * sync or once more than [PROGRESS_MIN_UNCLASSIFIED] messages need classifying.
	 */
	suspend fun sync(force: Boolean = false) {
		if (!syncMutex.tryLock()) return
		try {
			if (!smsSource.hasPermission()) return
			val startedAt = System.currentTimeMillis()
			rules.ensureLoaded()
			val fingerprint = rules.rulesFingerprint ?: return

			// Asked before counting: messages still to be written or deleted make the counts wrong.
			val allWritten = pendingWrites.get() == 0
			val onPhone = smsSource.countAll() ?: return
			val stored = queries.count().awaitAsOne()
			val current = queries.countWithFingerprint(fingerprint).awaitAsOne()
			if (!force && allWritten && stored == onPhone.toLong() && current == onPhone.toLong()) {
				Log.d(TAG, "sync skipped: all $onPhone messages are classified")
				_syncState.value = SyncState.Done(onPhone, 0, 0, System.currentTimeMillis() - startedAt, System.currentTimeMillis())
				return
			}
			var showProgress = force || onPhone - current > PROGRESS_MIN_UNCLASSIFIED
			ensureCacheLoaded()

            val seen = HashSet<Long>()
            var classified = 0
            var total = 0
            smsSource.queryAll()?.use { cursor ->
                val columns = PayamakColumns(cursor)
                total = cursor.count
                if (showProgress) _syncState.value = SyncState.Running(0, total)
                var index = 0
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val payamak = payamakFrom(cursor, columns, contact = null)
                    seen += payamak.id
                    val cached = cache[payamak.id]
                    if (cached != null && cached.fingerprint == fingerprint && cached.matches(payamak)) {
                        if (cached.read != payamak.read) {
                            cache[payamak.id] = cached.copy(read = payamak.read)
                            enqueue(PayamakStoreWriteAction.UpdateRead(payamak.id, payamak.read))
                        }
                        // Messages stored before their SIM was kept, or whose SIM became better known, get it now.
                        val sim = smsSource.simFor(payamak.subId)?.completedBy(cached.sim)
                        if (sim != null && cached.sim != sim) {
                            cache[payamak.id] = (cache[payamak.id] ?: cached).copy(sim = sim)
                            enqueue(PayamakStoreWriteAction.UpdateSim(payamak.id, sim))
                        }
                    } else {
                        val address = cursor.getString(columns.addressIndex) ?: ""
                        val contact = smsSource.contactFor(address)
                        val withContact = payamak.copy(origin = payamak.origin.copy(contact = contact))
                        store(withContact, engine.detect(withContact), fingerprint)
                        classified++
                    }
                    index++
                    if (!showProgress && classified > PROGRESS_MIN_UNCLASSIFIED) showProgress = true
                    if (index % PROGRESS_STEP == 0) {
                        if (showProgress) _syncState.value = SyncState.Running(index, total)
                        _verdictRevision.update { it + 1 }
                    }
                }
            }

			val removed = cache.keys.filter { it !in seen }
			for (id in removed) {
				cache.remove(id)
				enqueue(PayamakStoreWriteAction.Delete(id))
			}

            val duration = System.currentTimeMillis() - startedAt
            Log.d(TAG, "sync: total=$total classified=$classified removed=${removed.size} in ${duration}ms")
            _syncState.value = SyncState.Done(total, classified, removed.size, duration, System.currentTimeMillis())
            _verdictRevision.update { it + 1 }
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

	private suspend fun ensureCacheLoaded() {
		if (cacheLoaded) return
		loadMutex.withLock {
			if (cacheLoaded) return
			cacheRows(queries.listAll().awaitAsList())
			cacheLoaded = true
		}
	}

	private fun cacheRows(rows: List<PayamakEntity>) {
		for (row in rows) {
			val verdict = try {
				row.toCachedVerdict()
			} catch (e: Exception) {
				Log.w(TAG, "Dropping unreadable cached verdict ${row.payamak_id}", e)
				continue
			}
			// Verdicts computed since launch are newer than what is on disk.
			cache.putIfAbsent(row.payamak_id, verdict)
		}
	}

	/**
	 * The conversations passing [filter], newest first. Read from the table and read again whenever
	 * it changes.
	 */
	override fun conversations(filter: PayamaksFilter): Flow<List<PayamakThread>> {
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
		return combine(newest, idsContaining(filter.bodyQuery)) { threads, bodyIds ->
			threads.filter { filter.accepts(it, bodyIds) }
		}.flowOn(Dispatchers.IO)
	}

	/** Ids of the messages whose queryable text contains [query]; empty when it is blank. */
	private fun idsContaining(query: String): Flow<Set<Long>> {
		val normalized = query.trim().toQueryable()
		if (normalized.isEmpty()) return flowOf(emptySet())
		return queries.searchQueryable(normalized.escapeLike()).asFlow().map { it.awaitAsList().toHashSet() }
	}

	/** The stored message with its verdict; null if the row can't be read. */
	private fun PayamakEntity.toProcessed(): ProcessedPayamakModel? = try {
		val parsed = originOf(origin, contact = null)
		val contact = if (parsed.number != null) smsSource.contactFor(origin) else null
		val payamak = Payamak(
			payamak_id, received, parsed.copy(contact = contact), body,
			type.code, read != 0L, sim_id?.toInt() ?: Payamak.NO_SIM, origin,
		)
		ProcessedPayamakModel(payamak_id, payamak, toCachedVerdict().usability)
	} catch (e: Exception) {
		Log.w(TAG, "Skipping unreadable message $payamak_id", e)
		null
	}

	override suspend fun conversationOf(address: String, key: String?): StoredConversation = withContext(Dispatchers.IO) {
		conversationsReady.await()
		val known = queries.conversationsWithCountryCode().awaitAsList()
			.map { ConversationId(it.conversation_key, it.country_code?.toInt()) }
		val own = conversationIdOf(address)
		val id = known.find { it.key == key }
			?: key?.takeIf { queries.idsInConversation(it).awaitAsList().isNotEmpty() }?.let { ConversationId(it, null) }
			?: resolveConversations(if (own.countryCode == null) mapOf(own.key to emptyList()) else emptyMap(), known)[own.key]
			?: own
		val number = id.countryCode?.let { id.key.removePrefix(it.toString()) } ?: id.key
		StoredConversation(
			id = id,
			messageIds = queries.idsInConversation(id.key).awaitAsList().toHashSet(),
			otherIds = queries.idsInSimilarConversations(id.key, number.escapeLike()).awaitAsList().toHashSet(),
		)
	}

	/** Stores [ids] as read, as when their conversation was opened. */
	override fun markRead(ids: Collection<Long>) {
		for (id in ids) {
			cache.computeIfPresent(id) { _, cached -> cached.copy(read = true) }
			enqueue(PayamakStoreWriteAction.UpdateRead(id, true))
		}
	}

	/** The SIM [payamakId] went through, as stored; null if unknown. */
	override fun simOf(payamakId: Long): StoredSim? = cache[payamakId]?.sim

	private fun verdictOf(payamak: Payamak, usability: Usability, fingerprint: String, sim: StoredSim?) = CachedVerdict(
		address = payamak.address,
		received = payamak.received,
		type = payamak.type,
		bodyHash = payamak.body.hashCode(),
		read = payamak.read,
		usability = usability,
		fingerprint = fingerprint,
		sim = sim,
	)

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
		if (syncMutex.isLocked || pendingWrites.get() > written) return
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

	private fun store(payamak: Payamak, usability: Usability, fingerprint: String) {
		// Keep the SIM already stored when this copy of the message doesn't say which it was.
		val sim = cache[payamak.id]?.sim.let { stored -> smsSource.simFor(payamak.subId)?.completedBy(stored) ?: stored }
		cache[payamak.id] = verdictOf(payamak, usability, fingerprint, sim)
		val conversation = ownConversationOf(payamak)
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
					rules_fingerprint = fingerprint,
					processed_at = System.currentTimeMillis(),
					sim_id = sim?.id?.toLong(),
					sim_name = sim?.name,
					sim_number = sim?.number,
					sim_operator = sim?.operator,
					queryable = payamak.body.toQueryable(),
					conversation_key = conversation.key,
					country_code = conversation.countryCode?.toLong(),
				)
			)
		)
	}

	private fun enqueue(write: PayamakStoreWriteAction) {
		pendingWrites.incrementAndGet()
		writes.trySend(write)
	}

	private fun PayamakEntity.toCachedVerdict(): CachedVerdict {
		val results: List<ProcessResult> = gson.fromJson(process_results, processResultsType) ?: emptyList()
		return CachedVerdict(
			address = origin,
			received = received,
			type = type.code,
			bodyHash = body.hashCode(),
			read = read != 0L,
			usability = Usability(usability_class, UsabilityRate(rate.coerceIn(0.0, 1.0)), results),
			fingerprint = rules_fingerprint,
			sim = sim_id?.let { StoredSim(it.toInt(), sim_name, sim_number, sim_operator) },
		)
	}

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
							is PayamakStoreWriteAction.Delete -> queries.deleteById(write.id)
							PayamakStoreWriteAction.ResolveNumbers -> Unit // Done below.
						}
					}
				}
				resolveNumbersWhenWritten(written = batch.size)
			} catch (e: Exception) {
				Log.e(TAG, "Failed to persist ${batch.size} verdicts", e)
			} finally {
				pendingWrites.addAndGet(-batch.size)
			}
		}
	}

	private companion object {
		const val TAG = "PayamakStore"
		const val WRITE_BATCH_SIZE = 500
		const val LOOKUP_CHUNK_SIZE = 500 // SQLite allows 999 variables per statement.
		const val PROGRESS_STEP = 50

		/** Fewer unclassified messages than this are classified without showing progress. */
		const val PROGRESS_MIN_UNCLASSIFIED = 100
	}
}

/** [this] for a SQL LIKE pattern with `\` as the escape character. */
internal fun String.escapeLike(): String =
	replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
