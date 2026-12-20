package no1.payamax.vm

import android.content.ContentResolver
import android.database.Cursor
import android.util.Log
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.model.Conversation
import no1.payamax.model.PayamakThread
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.threadAddress
import no1.payamax.model.threadKeyOf
import no1.payamax.model.threadOf
import no1.payamax.modules.payamak.PayamakStoreService
import no1.payamax.modules.payamak.StoredVerdicts
import no1.payamax.modules.payamak.SyncState
import no1.payamax.services.PayamakColumns
import no1.payamax.utils.CONVERSATION_TYPES_SELECTION
import no1.payamax.utils.ContactCache
import no1.payamax.utils.payamakFrom
import no1.payamax.utils.storedAddressSpellings

/**
 * Holds the home list while the user is on another screen (a conversation, a message's detection
 * report, settings). Navigation disposes the home composable, so anything kept in `remember` would
 * be rebuilt from the top on return and the scroll position would be lost.
 *
 * The list never classifies messages itself. It reads a batch of received and sent
 * messages and looks the verdicts up in [store]: conversations with a verdict go to [threads], the others wait in [pending] until
 * the running sync or the store's process queue has handled them.
 */
class HomeListViewModel(private val store: PayamakStoreService) : ViewModel() {
    /** Conversations whose latest received message has a verdict, newest first. */
    val threads = mutableStateListOf<PayamakThread>()

    /** Conversations still without a verdict, by thread key. Main thread only. */
    private val pending = LinkedHashMap<String, Conversation>()

    /** Number of loaded conversations waiting to be processed. */
    var pendingCount by mutableIntStateOf(0)
        private set
    var cursorOffset by mutableIntStateOf(0)
        private set
    var hasMoreToLoad by mutableStateOf(true)
        private set
    var isLoadingMore by mutableStateOf(false)
        private set

    val listState = LazyListState()

    /** ON_RESUME events seen by the home screen; the first one is the screen's own start. */
    var resumeCount = 0

    // Guards the cursor and the seen sets, which are touched from background threads.
    private val inboxLock = Any()
    private val seenThreadKeys = mutableSetOf<String>()
    private val seenRawAddresses = mutableSetOf<String>()
    @Volatile
    private var cursor: Cursor? = null

    private val verdictMutex = Mutex()

    /** Held while messages are read and added to [pending], so older ones never replace newer ones. */
    private val readMutex = Mutex()

    /** Highest message id when the messages were last read; new messages get higher ones. */
    @Volatile
    private var highestSeenId = 0L

    init {
        viewModelScope.launch {
            val syncRunning = store.syncState.map { it is SyncState.Running }.distinctUntilChanged()
            combine(store.verdictRevision, syncRunning) { revision, running -> revision to running }
                .collect { applyStoredVerdicts() }
        }
    }

    /** The cursor over all messages the list pages through; queried once and closed with the ViewModel. */
    fun smsCursor(contentResolver: ContentResolver): Cursor? {
        cursor?.let { if (!it.isClosed) return it }
        return synchronized(inboxLock) {
            cursor?.takeIf { !it.isClosed } ?: run {
                highestSeenId = highestId(contentResolver)
                contentResolver.query(
                    "content://sms".toUri(), SMS_PROJECTION, CONVERSATION_TYPES_SELECTION, null, "date desc"
                ).also { cursor = it }
            }
        }
    }

    /**
     * Loads batches until [MIN_WANTED_PER_LOAD] conversations of the [wanted] categories were found.
     * Stops early when a batch has unprocessed messages, as they may turn out to be wanted too.
     */
    fun loadNextBatch(contentResolver: ContentResolver, wanted: Collection<PayamakUsabilityClass>) {
        if (isLoadingMore || !hasMoreToLoad || pendingCount > 0) return
        isLoadingMore = true
        viewModelScope.launch {
            try {
                var found = 0
                do {
                    val batch = readMutex.withLock {
                        withContext(Dispatchers.IO) { readBatch(contentResolver, cursorOffset) }.also {
                            cursorOffset = it.nextOffset
                            hasMoreToLoad = !it.reachedEnd
                            pending.putAll(it.conversations)
                            pendingCount = pending.size
                        }
                    }
                    val ids = batch.conversations.values.mapTo(HashSet()) { it.message.id }
                    val stored = applyStoredVerdicts().restrictedTo(ids)
                    val wantedCount = stored.countOf(wanted)
                    Log.d(
                        TAG, "batch of ${ids.size}: wanted=$wantedCount " +
                            "other=${stored.verdicts.size - wantedCount} unprocessed=${stored.unprocessed.size}"
                    )
                    found += wantedCount
                } while (found < MIN_WANTED_PER_LOAD && hasMoreToLoad && pendingCount == 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Loading the next batch failed", e)
                hasMoreToLoad = false
            } finally {
                isLoadingMore = false
            }
        }
    }

    /**
     * Brings the kept list up to date after returning to it, without reloading it: new messages and
     * re-ranked senders are processed first, then the rest of the inbox is synced.
     */
    fun onReturned(contentResolver: ContentResolver) {
        viewModelScope.launch {
            refreshFromInbox(contentResolver)
            applyStoredVerdicts(processNow = true)
            store.startSync()
        }
    }

    /** Adds new messages and drops deleted ones while the list is open. */
    suspend fun onMessagesChanged(contentResolver: ContentResolver) {
        refreshFromInbox(contentResolver)
        applyStoredVerdicts(processNow = true)
    }

    fun markRead(key: String) {
        val index = threads.indexOfFirst { it.key == key }
        if (index < 0 || threads[index].latestMessage.pp.payamak.read) return
        threads[index] = threads[index].withMessage { it.copy(payamak = it.payamak.copy(read = true)) }
    }

    /** Drops deleted conversations and keeps the inbox cursor from listing them again. */
    fun removeDeleted(threadKeys: Set<String>, rawAddresses: Set<String>) {
        synchronized(inboxLock) {
            seenThreadKeys += threadKeys
            seenRawAddresses += rawAddresses
        }
        threads.removeAll { it.key in threadKeys }
        pending.keys.removeAll(threadKeys)
        pendingCount = pending.size
    }

    /**
     * Moves pending conversations that have a verdict now into [threads] and updates the verdicts of
     * listed ones. What is still unprocessed is queued, unless a running sync will get to it anyway;
     * [processNow] queues it regardless.
     */
    private suspend fun applyStoredVerdicts(processNow: Boolean = false): StoredVerdicts = verdictMutex.withLock {
        val messages = pending.values.map { it.message } + threads.map { it.latestMessage.pp.payamak }
        if (messages.isEmpty()) return StoredVerdicts(emptyMap(), emptyList())
        val stored = store.storedVerdicts(messages)

        for (i in threads.indices) {
            val current = threads[i].latestMessage.pp
            val usability = stored.verdicts[current.id] ?: continue
            if (usability != current.usability || current.expectedPayamakUsabilityClass != null) {
                threads[i] = threads[i].withMessage {
                    it.copy(usability = usability, expectedPayamakUsabilityClass = null)
                }
            }
        }
        val wasAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        val previousNewest = threads.firstOrNull()?.key
        for ((key, conversation) in pending.toList()) {
            val payamak = conversation.message
            val usability = stored.verdicts[payamak.id] ?: continue
            pending.remove(key)
            // A newer message replaces the conversation's older row.
            threads.removeAll { it.key == key }
            val message = ReviewableProcessedPayamak(ProcessedPayamakModel(payamak.id, payamak, usability), false)
            val older = threads.indexOfFirst { it.newest.received < conversation.newest.received }
            threads.add(if (older < 0) threads.size else older, threadOf(message, key, conversation.lastSent))
        }
        pendingCount = pending.size
        // The list keeps its first visible row in place, which would hide newer ones above it.
        if (wasAtTop && threads.firstOrNull()?.key != previousNewest) listState.requestScrollToItem(0)

        if (processNow || store.syncState.value !is SyncState.Running) {
            store.enqueueUnprocessed(stored.unprocessed)
        }
        stored
    }

    private class InboxBatch(
        val conversations: Map<String, Conversation>,
        val nextOffset: Int,
        val reachedEnd: Boolean,
    )

    /** Reads on from [offset] until enough conversations not seen before were found. */
    private fun readBatch(contentResolver: ContentResolver, offset: Int): InboxBatch = synchronized(inboxLock) {
        val found = LinkedHashMap<String, Conversation>()
        val cursor = smsCursor(contentResolver)
        if (cursor == null || !cursor.moveToPosition(offset)) return InboxBatch(found, offset, reachedEnd = true)
        val columns = PayamakColumns(cursor)
        val target = if (offset == 0) FIRST_BATCH_SIZE else BATCH_SIZE
        var next = offset
        do {
            val address = cursor.getString(columns.addressIndex) ?: ""
            if (seenRawAddresses.add(address)) {
                val payamak = readPayamak(cursor, columns, address, contentResolver)
                val key = threadKeyOf(payamak)
                if (seenThreadKeys.add(key)) found[key] = conversationOf(payamak, address, contentResolver)
            }
            next++
        } while (cursor.moveToNext() && found.size < target && next - offset < MAX_ROWS_PER_BATCH)
        InboxBatch(found, next, reachedEnd = next >= cursor.count)
    }

    private fun readPayamak(
        cursor: Cursor, columns: PayamakColumns, address: String, contentResolver: ContentResolver,
    ): Payamak {
        val contact = if (address.isNotBlank()) ContactCache.getContact(address, contentResolver) else null
        return payamakFrom(cursor, columns, contact)
    }

    /** The conversation with [address] whose newest message is [newest]. */
    private fun conversationOf(
        newest: Payamak, address: String, contentResolver: ContentResolver, knownReceived: Payamak? = null,
    ): Conversation {
        if (!newest.isOutgoing) return Conversation(newest, lastSent = null)
        val received = latestReceived(address, contentResolver) ?: knownReceived
        return if (received != null) Conversation(received, lastSent = newest) else Conversation(newest, lastSent = null)
    }

    private fun highestId(contentResolver: ContentResolver): Long =
        contentResolver.query("content://sms".toUri(), arrayOf("_id"), null, null, "_id desc")
            ?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L

    private fun latestReceived(address: String, contentResolver: ContentResolver): Payamak? =
        latestMessage(address, "type = ${Payamak.MESSAGE_TYPE_INBOX}", contentResolver)

    private fun latestMessage(address: String, selection: String, contentResolver: ContentResolver): Payamak? {
        val spellings = contentResolver.storedAddressSpellings(address)
        if (spellings.isEmpty()) return null
        return contentResolver.query(
            "content://sms".toUri(), SMS_PROJECTION,
            "$selection AND (${spellings.joinToString(" OR ") { "address = ?" }})",
            spellings.toTypedArray(), "date desc"
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val columns = PayamakColumns(cursor)
            readPayamak(cursor, columns, cursor.getString(columns.addressIndex) ?: "", contentResolver)
        }
    }

    /**
     * Conversations with newer messages become pending (their old row stays until the new
     * message has a verdict). Those whose shown message was deleted fall back to what is left of
     * them, and are dropped if nothing is.
     */
    private suspend fun refreshFromInbox(contentResolver: ContentResolver) = readMutex.withLock {
        val latest = threads.associate {
            it.key to Conversation(it.latestMessage.pp.payamak, it.lastSent)
        } + pending
        try {
            val fresh = LinkedHashMap<String, Conversation>()
            val stillThere = mutableSetOf<Long>()
            withContext(Dispatchers.IO) {
                latest.values.flatMap { listOfNotNull(it.message.id, it.lastSent?.id) }.chunked(500).forEach { chunk ->
                    contentResolver.query(
                        "content://sms".toUri(), arrayOf("_id"),
                        "_id IN (${chunk.joinToString(",")})", null, null
                    )?.use { c -> while (c.moveToNext()) stillThere += c.getLong(0) }
                }

                // By id as well: a received message carries the network's time, which may be earlier
                // than that of one just sent from this phone.
                val newestLoaded = latest.values.maxOfOrNull { it.newest.received } ?: Long.MAX_VALUE
                val highestId = highestId(contentResolver)
                val freshAddresses = mutableSetOf<String>()
                contentResolver.query(
                    "content://sms".toUri(), SMS_PROJECTION,
                    "$CONVERSATION_TYPES_SELECTION AND (date > ? OR _id > ?)",
                    arrayOf(newestLoaded.toString(), highestSeenId.toString()), "date desc"
                )?.use { newer ->
                    val columns = PayamakColumns(newer)
                    while (newer.moveToNext()) {
                        val address = newer.getString(columns.addressIndex) ?: ""
                        freshAddresses += address
                        val payamak = readPayamak(newer, columns, address, contentResolver)
                        val key = threadKeyOf(payamak)
                        if (key !in fresh) {
                            val known = latest[key]?.without { it !in stillThere }
                            val updated = if (known == null || payamak.received >= known.newest.received) {
                                val received = known?.message?.takeIf { !it.isOutgoing }
                                conversationOf(payamak, address, contentResolver, received)
                            } else {
                                known.withEarlier(payamak)
                            }
                            if (updated != null) fresh[key] = updated
                        }
                    }
                }
                for ((key, known) in latest) {
                    if (key in fresh || listOfNotNull(known.message.id, known.lastSent?.id).all { it in stillThere }) continue
                    val address = known.message.origin.threadAddress()
                    val newest = latestMessage(address, CONVERSATION_TYPES_SELECTION, contentResolver) ?: continue
                    fresh[key] = conversationOf(newest, address, contentResolver)
                }
                synchronized(inboxLock) {
                    seenThreadKeys += fresh.keys
                    seenRawAddresses += freshAddresses
                }
                highestSeenId = highestId
            }
            // Only what was looked up can be known to be gone.
            val gone = latest.values.flatMap { listOfNotNull(it.message.id, it.lastSent?.id) }.toSet() - stillThere
            threads.removeAll { it.latestMessage.pp.id in gone }
            pending.values.removeAll { it.message.id in gone }
            for (i in threads.indices) {
                if (threads[i].lastSent?.id in gone) threads[i] = threads[i].copy(lastSent = null)
            }
            pending.replaceAll { _, it -> if (it.lastSent?.id in gone) Conversation(it.message, lastSent = null) else it }
            pending.putAll(fresh)
            pendingCount = pending.size
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Refreshing the home list failed", e)
        }
    }

    private fun PayamakThread.withMessage(change: (ProcessedPayamakModel) -> ProcessedPayamakModel) =
        copy(latestMessage = latestMessage.copy(pp = change(latestMessage.pp)))

    private fun StoredVerdicts.restrictedTo(ids: Set<Long>) =
        StoredVerdicts(verdicts.filterKeys { it in ids }, unprocessed.filter { it.id in ids })

    override fun onCleared() = synchronized(inboxLock) {
        cursor?.close()
        cursor = null
    }

    private companion object {
        const val TAG = "HomeList"
        const val FIRST_BATCH_SIZE = 25
        const val BATCH_SIZE = 15
        const val MAX_ROWS_PER_BATCH = 500
        const val MIN_WANTED_PER_LOAD = 10
        val SMS_PROJECTION = arrayOf("_id", "date", "address", "body", "type", "read")
    }
}
