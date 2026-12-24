package no1.payamax.modules.payamak

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.Usability
import no1.payamax.model.ConversationId
import no1.payamax.model.Conversation
import no1.payamax.model.PayamaksFilter
import no1.payamax.model.ReviewableProcessedPayamak

/**
 * PaX's own copy of the messages, which every screen reads, each stored with its usability. Classifying itself is the job of
 * [no1.payamax.contracts.PayamakUsabilityProcessorContract].
 */
interface PayamakStoreContract {
    val syncState: StateFlow<SyncState>

    /** Stores [payamak], a message in the SMS provider, with the [usability] it was given. */
    fun save(payamak: Payamak, usability: Usability)

    /** Classifies and stores [payamak], a message PaX has just put into the SMS provider. */
    suspend fun add(payamak: Payamak)

    /**
     * The conversations passing [filter], newest first. Follows every change to the stored messages.
     */
    fun conversations(filter: PayamaksFilter): Flow<List<Conversation>>

    /**
     * The conversation with [key] as it is now. If there is none (any more), it is the one that messages
     * of that number or title are put in, such as the same number with its country code.
     */
    suspend fun findConversation(key: String): ConversationId

    /** Up to [count] messages of the conversation with [key], newest first, after the first [skip]. */
    suspend fun messages(key: String, count: Int, skip: Int = 0): List<ReviewableProcessedPayamak>

    /** The messages of the conversation with [key] from [time] on, newest first. */
    suspend fun messagesSince(key: String, time: Long): List<ReviewableProcessedPayamak>

    /** Emits at once and then whenever stored messages were added, changed or deleted. */
    fun changes(): Flow<Unit>

    // These change the message in the SMS provider too.

    fun markRead(ids: Collection<Long>)

    /** Marks every message of the conversation with [key] as read, as when it was opened. */
    suspend fun markConversationRead(key: String)

    /** Stores the delivery [status] (Telephony.Sms.STATUS_*) of message [id]. */
    suspend fun setDeliveryStatus(id: Long, status: Int)

    /** Deletes the messages with these [ids]; returns how many were deleted, 0 if it failed. */
    suspend fun delete(ids: Collection<Long>): Int

    /** Deletes the conversations with these [keys]; returns how many messages were deleted, 0 if it failed. */
    suspend fun deleteConversations(keys: Collection<String>): Int

    /**
     * Brings the stored messages in line with the SMS provider, in the background. Unless [force] is
     * set, nothing is read when everything seems to be stored already.
     */
    fun startSync(force: Boolean = false)

    /** Looks the SIMs up again, as after the phone permission was granted, and stores them anew. */
    fun refreshSims()
}
