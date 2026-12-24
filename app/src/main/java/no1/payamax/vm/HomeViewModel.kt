package no1.payamax.vm

import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import no1.payamax.model.PayamakThread
import no1.payamax.model.PayamaksFilter
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.modules.payamak.SyncState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Holds the home list while the user is on another screen (a conversation, a message's detection
 * report, settings). Navigation disposes the home composable, so anything kept in `remember` would
 * be rebuilt from the top on return and the scroll position would be lost.
 *
 * The conversations are read from the stored messages (`PayamakEntity`) with the current
 * [PayamaksFilter], which includes the search, and follow every change to that table. The list never reads the SMS
 * provider or classifies messages itself: [store] syncs the provider into the table.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HomeViewModel(private val store: PayamakStoreContract) : ViewModel() {
    private val filter = MutableStateFlow<PayamaksFilter?>(null)

    /** The searched text of the conversations being shown. */
    private var shownQuery = ""

    /** Conversations deleted here that the store still has until its next sync. */
    private val deletedKeys = MutableStateFlow(emptySet<String>())

    /** The conversations to show, newest first; null until they were first read. */
    val threads: StateFlow<List<PayamakThread>?> =
        filter.filterNotNull()
            // Waits for a pause in typing, but shows another category at once.
            .debounce { if (it.bodyQuery == shownQuery) Duration.ZERO else SEARCH_DEBOUNCE_MILLIS.milliseconds }
            .flatMapLatest {
                shownQuery = it.bodyQuery
                store.conversations(it)
            }
            .combine(deletedKeys) { threads, deleted ->
                if (deleted.isEmpty()) threads else threads.filter { it.key !in deleted }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val listState = LazyListState()

    init {
        // Once a sync has finished, deleted messages are gone from the table too.
        viewModelScope.launch {
            store.syncState.collect { if (it is SyncState.Done) deletedKeys.value = emptySet() }
        }
    }

    /** ON_RESUME events seen by the home screen; the first one is the screen's own start. */
    var resumeCount = 0

    fun setFilter(value: PayamaksFilter) {
        filter.value = value
    }

    /** Brings the table up to date after returning to the list, such as after re-ranking a sender. */
    fun onReturned() = store.startSync()

    /** Stores messages that arrived, were sent or were deleted while the list is open. */
    fun onMessagesChanged() = store.startSync()

    fun markRead(thread: PayamakThread) {
        val latest = thread.latestMessage.pp.payamak
        if (!latest.read) store.markRead(listOf(latest.id))
    }

    /** Hides deleted conversations at once; the sync then removes their messages from the table. */
    fun removeDeleted(threadKeys: Set<String>) {
        deletedKeys.update { it + threadKeys }
        store.startSync()
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MILLIS = 150L
    }
}
