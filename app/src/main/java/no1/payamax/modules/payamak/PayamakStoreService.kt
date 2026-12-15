package no1.payamax.modules.payamak

import android.util.Log
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamakEntityQueries
import no1.payamax.model.ProcessResult
import no1.payamax.services.PayamakColumns
import no1.payamax.utils.payamakFrom
import java.util.concurrent.ConcurrentHashMap

/**
 * Stores every SMS together with its verdict in the local `PayamakEntity` table, so messages are
 * classified once instead of on every display.
 *
 * - [sync] walks the whole SMS provider (run at startup and whenever the message list resumes),
 *   classifying only new, changed or stale messages and dropping deleted ones.
 * - [detect] answers from the cache when the verdict is still valid and otherwise runs the engine
 *   and caches the result, so every screen benefits even before [sync] finishes.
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
) : PayamakUsabilityProcessorContract {

    sealed interface SyncState {
        data object Idle : SyncState
        data class Running(val processed: Int, val total: Int) : SyncState
        data class Done(
            val total: Int,
            val classified: Int,
            val removed: Int,
            val durationMillis: Long,
            val finishedAt: Long,
        ) : SyncState
    }

    private data class CachedVerdict(
        val originKey: String,
        val received: Long,
        val type: Int,
        val bodyHash: Int,
        val read: Boolean,
        val usability: Usability,
        val fingerprint: String,
    ) {
        fun matches(payamak: Payamak): Boolean =
            received == payamak.received &&
                type == payamak.type &&
                bodyHash == payamak.body.hashCode() &&
                originKey == payamak.originKey()
    }

    private sealed interface Write {
        data class Upsert(val entity: PayamakEntity) : Write
        data class UpdateRead(val id: Long, val read: Boolean) : Write
        data class Delete(val id: Long) : Write
    }

    private val cache = ConcurrentHashMap<Long, CachedVerdict>()
    private val writes = Channel<Write>(Channel.UNLIMITED)
    private val pendingWrites = java.util.concurrent.atomic.AtomicInteger(0)
    private val syncMutex = Mutex()
    private val loadMutex = Mutex()
    private val gson = Gson()
    private val processResultsType = object : TypeToken<List<ProcessResult>>() {}.type

    @Volatile
    private var cacheLoaded = false

    private val _state = MutableStateFlow<SyncState>(SyncState.Idle)
    val state: StateFlow<SyncState> = _state.asStateFlow()

    init {
        scope.launch { writeLoop() }
    }

    override fun detect(payamak: Payamak): Usability {
        val fingerprint = rules.rulesFingerprint
        val cacheable = fingerprint != null && payamak.id > 0
        if (cacheable) {
            val cached = cache[payamak.id]
            if (cached != null && cached.fingerprint == fingerprint && cached.matches(payamak)) {
                return cached.usability
            }
        }
        val usability = engine.detect(payamak)
        if (cacheable) store(payamak, usability, fingerprint!!)
        return usability
    }

    /** Starts [sync] in the background; does nothing if one is already running. */
    fun startSync() {
        scope.launch { sync() }
    }

    /** Waits until queued writes are in the database (for tests). */
    internal suspend fun awaitWrites() {
        while (pendingWrites.get() > 0) kotlinx.coroutines.yield()
    }

    /** Brings the table in line with the SMS provider. Returns immediately if a sync is running. */
    suspend fun sync() {
        if (!syncMutex.tryLock()) return
        try {
            if (!smsSource.hasPermission()) return
            val startedAt = System.currentTimeMillis()
            rules.ensureLoaded()
            val fingerprint = rules.rulesFingerprint ?: return
            ensureCacheLoaded()

            val seen = HashSet<Long>()
            var classified = 0
            var total = 0
            smsSource.queryAll()?.use { cursor ->
                val columns = PayamakColumns(cursor)
                total = cursor.count
                _state.value = SyncState.Running(0, total)
                var index = 0
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val payamak = payamakFrom(cursor, columns, contact = null)
                    seen += payamak.id
                    val cached = cache[payamak.id]
                    if (cached != null && cached.fingerprint == fingerprint && cached.matches(payamak)) {
                        if (cached.read != payamak.read) {
                            cache[payamak.id] = cached.copy(read = payamak.read)
                            enqueue(Write.UpdateRead(payamak.id, payamak.read))
                        }
                    } else {
                        val address = cursor.getString(columns.addressIndex) ?: ""
                        val contact = smsSource.contactFor(address)
                        val withContact = payamak.copy(origin = payamak.origin.copy(contact = contact))
                        store(withContact, engine.detect(withContact), fingerprint)
                        classified++
                    }
                    index++
                    if (index % 200 == 0) _state.value = SyncState.Running(index, total)
                }
            }

            val removed = cache.keys.filter { it !in seen }
            for (id in removed) {
                cache.remove(id)
                enqueue(Write.Delete(id))
            }

            val duration = System.currentTimeMillis() - startedAt
            Log.d(TAG, "sync: total=$total classified=$classified removed=${removed.size} in ${duration}ms")
            _state.value = SyncState.Done(total, classified, removed.size, duration, System.currentTimeMillis())
        } catch (e: SecurityException) {
            Log.w(TAG, "sync skipped: no SMS permission", e)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "sync failed", e)
            _state.value = SyncState.Idle
        } finally {
            syncMutex.unlock()
        }
    }

    private suspend fun ensureCacheLoaded() {
        if (cacheLoaded) return
        loadMutex.withLock {
            if (cacheLoaded) return
            for (row in queries.listAll().awaitAsList()) {
                val verdict = try {
                    row.toCachedVerdict()
                } catch (e: Exception) {
                    Log.w(TAG, "Dropping unreadable cached verdict ${row.payamak_id}", e)
                    continue
                }
                // Verdicts computed since launch are newer than what is on disk.
                cache.putIfAbsent(row.payamak_id, verdict)
            }
            cacheLoaded = true
        }
    }

    private fun store(payamak: Payamak, usability: Usability, fingerprint: String) {
        cache[payamak.id] = CachedVerdict(
            originKey = payamak.originKey(),
            received = payamak.received,
            type = payamak.type,
            bodyHash = payamak.body.hashCode(),
            read = payamak.read,
            usability = usability,
            fingerprint = fingerprint,
        )
        enqueue(
            Write.Upsert(
                PayamakEntity(
                    payamak_id = payamak.id,
                    origin = payamak.originKey(),
                    body = payamak.body,
                    received = payamak.received,
                    type = payamak.type.toLong(),
                    read = if (payamak.read) 1L else 0L,
                    usability_class = usability.clazz,
                    rate = usability.rate.probability,
                    process_results = gson.toJson(usability.processResults),
                    rules_fingerprint = fingerprint,
                    processed_at = System.currentTimeMillis(),
                )
            )
        )
    }

    private fun enqueue(write: Write) {
        pendingWrites.incrementAndGet()
        writes.trySend(write)
    }

    private fun PayamakEntity.toCachedVerdict(): CachedVerdict {
        val results: List<ProcessResult> = gson.fromJson(process_results, processResultsType) ?: emptyList()
        return CachedVerdict(
            originKey = origin,
            received = received,
            type = type.toInt(),
            bodyHash = body.hashCode(),
            read = read != 0L,
            usability = Usability(usability_class, UsabilityRate(rate.coerceIn(0.0, 1.0)), results),
            fingerprint = rules_fingerprint,
        )
    }

    /** Applies queued writes in batched transactions on the IO dispatcher. */
    private suspend fun writeLoop() {
        for (first in writes) {
            val batch = mutableListOf(first)
            while (batch.size < WRITE_BATCH_SIZE) {
                batch += writes.tryReceive().getOrNull() ?: break
            }
            try {
                queries.transaction {
                    for (write in batch) {
                        when (write) {
                            is Write.Upsert -> queries.upsert(write.entity)
                            is Write.UpdateRead -> queries.updateRead(if (write.read) 1L else 0L, write.id)
                            is Write.Delete -> queries.deleteById(write.id)
                        }
                    }
                }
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
    }
}

/** Sender key of the message: its title, or its normalized number. */
private fun Payamak.originKey(): String = origin.origin()
