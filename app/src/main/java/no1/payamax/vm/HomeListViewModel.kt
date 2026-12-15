package no1.payamax.vm

import android.content.ContentResolver
import android.database.Cursor
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import no1.payamax.model.PayamakThread

/**
 * Holds the home list while the user is on another screen (a conversation, a message's detection
 * report, settings). Navigation disposes the home composable, so anything kept in `remember` would
 * be rebuilt from the top on return and the scroll position would be lost.
 */
class HomeListViewModel : ViewModel() {
    val threads = mutableStateListOf<PayamakThread>()

    // Touched from the loading coroutine under `synchronized(cursor)`.
    val seenThreadKeys = mutableSetOf<String>()
    val seenRawAddresses = mutableSetOf<String>()

    var cursorOffset by mutableIntStateOf(0)
    var hasMoreToLoad by mutableStateOf(true)
    var isLoadingMore by mutableStateOf(false)

    val listState = LazyListState()

    /** ON_RESUME events seen by the home screen; the first one is the screen's own start. */
    var resumeCount = 0

    private var cursor: Cursor? = null

    /** The inbox cursor the list pages through; queried once and closed with the ViewModel. */
    fun inboxCursor(contentResolver: ContentResolver): Cursor? {
        cursor?.let { if (!it.isClosed) return it }
        return contentResolver.query(
            "content://sms/inbox".toUri(), INBOX_PROJECTION, null, null, "date desc"
        ).also { cursor = it }
    }

    override fun onCleared() {
        cursor?.let { synchronized(it) { it.close() } }
        cursor = null
    }

    companion object {
        val INBOX_PROJECTION = arrayOf("_id", "date", "address", "body", "read")
    }
}
