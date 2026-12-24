package no1.payamax.vm

import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.contracts.cellNumberOrNull
import android.content.ContentResolver
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import no1.payamax.contracts.Contact
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.contracts.cellNumber
import no1.payamax.model.ConversationId
import no1.payamax.model.mergeConversation
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.SmsSendStatus
import no1.payamax.services.SmsSenderService
import no1.payamax.utils.ContactCache
import no1.payamax.utils.SmsAddressUtils
import java.util.concurrent.atomic.AtomicLong

class ConversationViewModel : ViewModel() {

    val messages = mutableStateListOf<ReviewableProcessedPayamak>()

    var isLoading by mutableStateOf(true)
        private set

    var isPageLoading by mutableStateOf(false)
        private set

    var cachedContact by mutableStateOf<Contact?>(null)
        private set

    var canReply by mutableStateOf(false)
        private set

    /** The number to show, look up and write to, or the sender's title. */
    var number by mutableStateOf("")
        private set

    /** The key the conversation was opened with, and its number as it was typed or received, if given. */
    private var openedKey = ""
    private var givenNumber: String? = null

    /** Messages loaded from the database, i.e. without those only known to this screen. */
    private val storedCount get() = messages.count { it.pp.id > 0 }
    // A small first page opens the conversation quickly; the large pages after it, loaded in the
    // background straight away, keep older messages there before they are scrolled to.
    private val firstPageSize = 50
    private val pageSize = 200
    var hasMore by mutableStateOf(true)
        private set

    private val tempIdGenerator = AtomicLong(-1L)

    /** Asked anew each time, as a new message may have added the country code to the conversation's key. */
    private suspend fun currentId(store: PayamakStoreContract): ConversationId = store.findConversation(openedKey)

    private fun numberOf(id: ConversationId, stored: List<ReviewableProcessedPayamak>): String =
        id.numberToDial(givenNumber ?: stored.firstOrNull()?.pp?.payamak?.address)

    /** Loads the conversation with [key]. It may have no stored messages yet if its [givenNumber] is known. */
    fun loadConversation(
        contentResolver: ContentResolver,
        key: String,
        givenNumber: String?,
        store: PayamakStoreContract
    ) {
        if (openedKey == key && (messages.isNotEmpty() || !isLoading)) {
            return
        }

        openedKey = key
        this.givenNumber = givenNumber
        number = givenNumber ?: key
        canReply = SmsAddressUtils.canReplyToAddress(key)
        isLoading = true
        isPageLoading = true
        messages.clear()
        hasMore = true

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val id = currentId(store)
                val initialList = store.messages(id.key, firstPageSize)
                val currentNumber = numberOf(id, initialList)
                val contactInfo = ContactCache.getContact(currentNumber, contentResolver)

                Log.d("Conversation", "loadConversation finished for key='${id.key}', loaded=${initialList.size}, canReply=$canReply")

                store.markConversationRead(id.key)

                withContext(Dispatchers.Main) {
                    number = currentNumber
                    cachedContact = contactInfo
                    messages.addAll(initialList)
                    if (initialList.size < firstPageSize) {
                        hasMore = false
                    }
                }
            } catch (e: Exception) {
                Log.e("Conversation", "Error loading conversation '$key'", e)
            } finally {
                withContext(Dispatchers.Main) {
                    isLoading = false
                    isPageLoading = false
                }
            }
        }
    }

    fun loadNextPage(store: PayamakStoreContract) {
        if (!hasMore || isPageLoading || isLoading) return
        isPageLoading = true

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val key = currentId(store).key
                val offset = withContext(Dispatchers.Main) { storedCount }
                val pageList = store.messages(key, pageSize, skip = offset)

                Log.d("Conversation", "loadNextPage loaded=${pageList.size}, offset=$offset")

                withContext(Dispatchers.Main) {
                    if (pageList.isEmpty()) {
                        hasMore = false
                    } else {
                        val existingIds = messages.map { it.pp.id }.toHashSet()
                        val uniqueItems = pageList.filter { !existingIds.contains(it.pp.id) }
                        messages.addAll(uniqueItems)
                        if (pageList.size < pageSize || uniqueItems.isEmpty()) {
                            hasMore = false
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("Conversation", "Error loading next page", e)
                hasMore = false
            } finally {
                withContext(Dispatchers.Main) {
                    isPageLoading = false
                }
            }
        }
    }

    fun sendMessage(
        context: Context,
        body: String,
        subId: Int = Payamak.NO_SIM,
        onSendFailed: (String?) -> Unit = {}
    ) {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || !SmsAddressUtils.canReplyToAddress(number)) return

        val tempId = tempIdGenerator.getAndDecrement()
        val normalizedDest = SmsAddressUtils.normalizeSmsDestination(number)
        val digitsOnly = normalizedDest.filter { it.isDigit() }
        val cellNum = normalizedDest.cellNumberOrNull() ?: digitsOnly.toLongOrNull()?.cellNumber()
        val origin = Origin(
            number = cellNum,
            title = if (cellNum == null) normalizedDest else null,
            contact = cachedContact
        )
        val outgoingPayamak = Payamak(
            id = tempId,
            received = System.currentTimeMillis(),
            origin = origin,
            body = trimmed,
            type = Payamak.MESSAGE_TYPE_OUTBOX,
            subId = subId
        )
        val optimisticMessage = ReviewableProcessedPayamak(
            pp = ProcessedPayamakModel(
                id = tempId,
                payamak = outgoingPayamak,
                usability = Usability(PayamakUsabilityClass.Usable, UsabilityRate(1.0), emptyList())
            ),
            selected = false,
            sendStatus = SmsSendStatus.SENDING
        )

        messages.add(0, optimisticMessage)

        dispatchSms(context, normalizedDest, tempId, trimmed, subId, onSendFailed)
    }

    fun retryMessage(
        context: Context,
        failedMessage: ReviewableProcessedPayamak,
        onSendFailed: (String?) -> Unit = {}
    ) {
        val normalizedDest = SmsAddressUtils.normalizeSmsDestination(number)
        if (!SmsAddressUtils.canReplyToAddress(normalizedDest)) return

        val msgId = failedMessage.pp.id
        updateMessageSendStatus(msgId, Payamak.MESSAGE_TYPE_OUTBOX, SmsSendStatus.SENDING)
        dispatchSms(context, normalizedDest, msgId, failedMessage.pp.payamak.body, failedMessage.pp.payamak.subId, onSendFailed)
    }

    private fun dispatchSms(
        context: Context,
        destination: String,
        messageId: Long,
        body: String,
        subId: Int,
        onSendFailed: (String?) -> Unit
    ) {
        SmsSenderService.sendSms(
            context = context,
            destinationAddress = destination,
            body = body,
            subId = subId
        ) { success, error ->
            viewModelScope.launch(Dispatchers.Main) {
                if (success) {
                    updateMessageSendStatus(messageId, Payamak.MESSAGE_TYPE_SENT, SmsSendStatus.SENT)
                } else {
                    updateMessageSendStatus(messageId, Payamak.MESSAGE_TYPE_FAILED, SmsSendStatus.FAILED)
                    onSendFailed(error)
                }
            }
        }
    }

    private fun updateMessageSendStatus(messageId: Long, newType: Int, newStatus: SmsSendStatus) {
        val index = messages.indexOfFirst { it.pp.id == messageId }
        if (index != -1) {
            val current = messages[index]
            messages[index] = current.copy(
                pp = current.pp.copy(
                    payamak = current.pp.payamak.copy(type = newType)
                ),
                sendStatus = newStatus
            )
        }
    }

    /** Forgets the categories the user chose when reporting messages. */
    fun clearExpectedCategories() {
        for ((index, message) in messages.withIndex().toList()) {
            if (message.pp.expectedPayamakUsabilityClass != null) {
                messages[index] = message.copy(pp = message.pp.copy(expectedPayamakUsabilityClass = null))
            }
        }
    }

    /**
     * Deletes the messages with these [ids] and returns whether any was deleted. Those only known
     * to this screen (not stored yet, or failed to send) are just taken off it.
     */
    suspend fun deleteMessages(store: PayamakStoreContract, ids: Set<Long>): Boolean {
        val stored = ids.filter { it > 0 }
        if (stored.isNotEmpty() && store.delete(stored) == 0) return false
        return messages.removeAll { it.pp.id in ids }
    }

    /**
     * Adds new messages and applies changes to the loaded ones, keeping the pages loaded so far.
     * Returns whether anything changed. Call on the main thread.
     */
    suspend fun refresh(store: PayamakStoreContract): Boolean {
        snapshotFlow { isLoading || isPageLoading }.first { !it }
        try {
            val oldestLoaded = messages.filter { it.pp.id > 0 }.minOfOrNull { it.pp.payamak.received }
            val id = currentId(store)
            val key = id.key
            val stored = if (oldestLoaded == null) store.messages(key, firstPageSize) else store.messagesSince(key, oldestLoaded)
            store.markConversationRead(key)
            if (stored.isNotEmpty()) number = numberOf(id, stored)

            val merged = mergeConversation(messages.toList(), stored)
            // Older messages may still be on their way into the database.
            hasMore = hasMore || store.messages(key, 1, skip = merged.count { it.pp.id > 0 }).isNotEmpty()
            if (merged == messages.toList()) return false
            messages.clear()
            messages.addAll(merged)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Conversation", "Error refreshing conversation", e)
            return false
        }
    }
}
