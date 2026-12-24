package no1.payamax.modules.payamak

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.Usability
import no1.payamax.model.PayamakThread
import no1.payamax.model.PayamaksFilter

/**
 * PaX's own copy of the messages, each stored with its usability. Classifying itself is the job of
 * [no1.payamax.contracts.PayamakUsabilityProcessorContract].
 */
interface PayamakStoreContract {
    val syncState: StateFlow<SyncState>

    /** Stores [payamak], a message in the SMS provider, with the [usability] it was given. */
    fun save(payamak: Payamak, usability: Usability)

    /**
     * The stored usability of [payamak]. If there is none, or it was computed under older rules, the
     * message is classified and saved first.
     */
    fun usabilityOf(payamak: Payamak): Usability

    /** Reads the messages with [ids] into memory, so that [usabilityOf] finds them there. */
    suspend fun preload(ids: Collection<Long>)

    /**
     * The conversations passing [filter], newest first. Follows every change to the stored messages.
     */
    fun conversations(filter: PayamaksFilter): Flow<List<PayamakThread>>

    /**
     * The conversation with [key] or, if there is none (any more), the one messages of [address] are in.
     */
    suspend fun conversationOf(address: String, key: String? = null): StoredConversation

    /** Stores [ids] as read, as when their conversation was opened. */
    fun markRead(ids: Collection<Long>)

    /** The SIM [payamakId] went through, as stored; null if unknown. */
    fun simOf(payamakId: Long): StoredSim?

    /**
     * Brings the stored messages in line with the SMS provider, in the background. Unless [force] is
     * set, nothing is read when everything seems to be stored already.
     */
    fun startSync(force: Boolean = false)

    /** Looks the SIMs up again, as after the phone permission was granted, and stores them anew. */
    fun refreshSims()
}
