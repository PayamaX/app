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

/**
 * Holds the home list while the user is on another screen (a conversation, a message's detection
 * report, settings). Navigation disposes the home composable, so anything kept in `remember` would
 * be rebuilt from the top on return and the scroll position would be lost.
 *
 * The conversations are read from the stored messages (`PayamakEntity`) with the current
 * [PayamaksFilter] and search, and follow every change to that table. The list never reads the SMS
 * provider or classifies messages itself: [store] syncs the provider into the table.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HomeListViewModel(private val store: PayamakStoreContract) : ViewModel() {
    private val filter = MutableStateFlow<PayamaksFilter?>(null)
    private val search = MutableStateFlow("")

    /** Conversations deleted here that the store still has until its next sync. */
    private val deletedKeys = MutableStateFlow(emptySet<String>())

    /** The conversations to show, newest first; null until they were first read. */
    val threads: StateFlow<List<PayamakThread>?> =
        combine(filter.filterNotNull(), search.debounce(SEARCH_DEBOUNCE_MILLIS)) { f, s -> f to s }
            .flatMapLatest { (f, s) -> store.conversations(f, s) }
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

    fun setSearch(query: String) {
        search.value = query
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
