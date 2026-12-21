package no1.payamax.vm

import no1.payamax.modules.payamak.PayamakStoreService
import no1.payamax.contracts.cellNumberOrNull
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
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
import no1.payamax.model.mergeConversation
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.SmsSendStatus
import no1.payamax.services.PayamakColumns
import no1.payamax.services.SmsSenderService
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.utils.CONVERSATION_TYPES_SELECTION
import no1.payamax.utils.ContactCache
import no1.payamax.utils.SmsAddressUtils
import no1.payamax.utils.SmsDeleteHelper
import no1.payamax.utils.processFast
import no1.payamax.utils.storedAddressSpellings
import java.util.concurrent.atomic.AtomicLong

class ThreadConversationViewModel : ViewModel() {

    val messages = mutableStateListOf<ReviewableProcessedPayamak>()

    var isLoading by mutableStateOf(true)
        private set

    var isPageLoading by mutableStateOf(false)
        private set

    var cachedContact by mutableStateOf<Contact?>(null)
        private set

    var canReply by mutableStateOf(false)
        private set

    private var loadedAddress: String? = null
    /** Messages loaded from the SMS provider, i.e. without those only known to this screen. */
    private val storedCount get() = messages.count { it.pp.id > 0 }
    // A small first page opens the conversation quickly; the large pages after it, loaded in the
    // background straight away, keep older messages there before they are scrolled to.
    private val firstPageSize = 50
    private val pageSize = 200
    var hasMore by mutableStateOf(true)
        private set

    private val tempIdGenerator = AtomicLong(-1L)
    private val smsProjection = arrayOf("_id", "date", "address", "body", "type", "sub_id", "status")

    private fun buildSelection(
        contentResolver: ContentResolver, address: String, title: String
    ): Pair<String, Array<String>> {
        val spellings = contentResolver.storedAddressSpellings(address).ifEmpty { setOf(title) }
        val addressClause = spellings.joinToString(separator = " OR ") { "address = ?" }
        return "$CONVERSATION_TYPES_SELECTION AND ($addressClause)" to spellings.toTypedArray()
    }

    /**
     * Marks unread inbox messages of this thread as read. Only the default SMS app may write to
     * the SMS provider, so failures are expected otherwise and are ignored.
     */
    private fun markThreadAsRead(
        contentResolver: ContentResolver,
        selection: String,
        selectionArgs: Array<String>
    ) {
        val unreadSelection = "read = 0 AND type = ${Payamak.MESSAGE_TYPE_INBOX} AND ($selection)"
        // The home list shows the stored copies, so they are marked read too.
        val unread = try {
            contentResolver.query(Uri.parse("content://sms"), arrayOf("_id"), unreadSelection, selectionArgs, null)
                ?.use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }.orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
        try {
            val values = android.content.ContentValues().apply {
                put(android.provider.Telephony.Sms.READ, 1)
                put(android.provider.Telephony.Sms.SEEN, 1)
            }
            contentResolver.update(Uri.parse("content://sms"), values, unreadSelection, selectionArgs)
        } catch (e: Exception) {
            Log.d("ThreadConv", "Could not mark thread as read: ${e.message}")
        }
        if (unread.isNotEmpty()) {
            org.koin.java.KoinJavaComponent.get<PayamakStoreService>(PayamakStoreService::class.java).markRead(unread)
        }
    }

    fun loadThread(
        contentResolver: ContentResolver,
        address: String,
        title: String,
        engine: PayamakUsabilityProcessorContract
    ) {
        if (loadedAddress == address && (messages.isNotEmpty() || !isLoading)) {
            return
        }

        loadedAddress = address
        canReply = SmsAddressUtils.canReplyToAddress(address)
        isLoading = true
        isPageLoading = true
        messages.clear()
        hasMore = true

        viewModelScope.launch(Dispatchers.IO) {
            var contactInfo: Contact? = null
            try {
                val cleaned = SmsAddressUtils.cleanAddress(address)
                val digitsOnly = cleaned.filter { it.isDigit() }
                val searchNum = if (digitsOnly.length >= 4) digitsOnly else address
                contactInfo = ContactCache.getContact(searchNum, contentResolver)

                val smsUri = Uri.parse("content://sms")
                val (selection, selectionArgs) = buildSelection(contentResolver, address, title)

                val initialList = mutableListOf<ReviewableProcessedPayamak>()
                contentResolver.query(
                    smsUri,
                    smsProjection,
                    selection,
                    selectionArgs,
                    "date desc"
                )?.use { cursor ->
                    val payamakColumns = PayamakColumns(cursor)
                    preloadVerdicts(engine, cursor, payamakColumns, 0, firstPageSize)
                    if (cursor.moveToFirst()) {
                        var count = 0
                        do {
                            val msg = processFast(cursor, payamakColumns, engine, contactInfo)
                            initialList.add(msg)
                            count++
                        } while (cursor.moveToNext() && count < firstPageSize)
                    }
                }

                Log.d("ThreadConv", "loadThread finished for address='$address', loaded=${initialList.size}, canReply=$canReply")

                markThreadAsRead(contentResolver, selection, selectionArgs)

                withContext(Dispatchers.Main) {
                    cachedContact = contactInfo
                    messages.addAll(initialList)
                    if (initialList.size < firstPageSize) {
                        hasMore = false
                    }
                }
            } catch (e: Exception) {
                Log.e("ThreadConv", "Error loading thread for address='$address'", e)
            } finally {
                withContext(Dispatchers.Main) {
                    isLoading = false
                    isPageLoading = false
                }
            }
        }
    }

    /**
     * Reads the stored categories of the [count] messages from [start] in [cursor], so that sorting
     * them doesn't run the classifier again. Leaves the cursor's position undefined.
     */
    private suspend fun preloadVerdicts(
        engine: PayamakUsabilityProcessorContract,
        cursor: android.database.Cursor,
        columns: PayamakColumns,
        start: Int,
        count: Int,
    ) {
        val store = engine as? PayamakStoreService ?: return
        val ids = ArrayList<Long>(count)
        if (cursor.moveToPosition(start)) {
            do ids += cursor.getLong(columns.idIndex) while (ids.size < count && cursor.moveToNext())
        }
        store.preload(ids)
    }

    fun loadNextPage(
        contentResolver: ContentResolver,
        address: String,
        title: String,
        engine: PayamakUsabilityProcessorContract
    ) {
        if (!hasMore || isPageLoading || isLoading) return
        isPageLoading = true

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (selection, selectionArgs) = buildSelection(contentResolver, address, title)
                val smsUri = Uri.parse("content://sms")
                val pageList = mutableListOf<ReviewableProcessedPayamak>()
                val offset = withContext(Dispatchers.Main) { storedCount }

                contentResolver.query(
                    smsUri,
                    smsProjection,
                    selection,
                    selectionArgs,
                    "date desc"
                )?.use { cursor ->
                    val payamakColumns = PayamakColumns(cursor)
                    preloadVerdicts(engine, cursor, payamakColumns, offset, pageSize)
                    if (cursor.moveToPosition(offset)) {
                        var count = 0
                        do {
                            val msg = processFast(cursor, payamakColumns, engine, cachedContact)
                            pageList.add(msg)
                            count++
                        } while (cursor.moveToNext() && count < pageSize)
                    }
                }

                Log.d("ThreadConv", "loadNextPage loaded=${pageList.size}, offset=$offset")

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
                Log.e("ThreadConv", "Error loading next page", e)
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
        address: String,
        body: String,
        subId: Int = Payamak.NO_SIM,
        onSendFailed: (String?) -> Unit = {}
    ) {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || !SmsAddressUtils.canReplyToAddress(address)) return

        val tempId = tempIdGenerator.getAndDecrement()
        val normalizedDest = SmsAddressUtils.normalizeSmsDestination(address)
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
        address: String,
        failedMessage: ReviewableProcessedPayamak,
        onSendFailed: (String?) -> Unit = {}
    ) {
        val normalizedDest = SmsAddressUtils.normalizeSmsDestination(address)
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

    fun refreshMessage(updatedMsg: ReviewableProcessedPayamak) {
        val index = messages.indexOfFirst { it.pp.id == updatedMsg.pp.id }
        if (index != -1) {
            messages[index] = updatedMsg
        }
    }

    /**
     * Deletes the messages with these [ids] and returns whether any was deleted. Those only known
     * to this screen (not stored yet, or failed to send) are just taken off it.
     */
    suspend fun deleteMessages(contentResolver: ContentResolver, ids: Set<Long>): Boolean {
        val stored = ids.filter { it > 0 }
        if (stored.isNotEmpty() && SmsDeleteHelper.deleteMessages(contentResolver, stored) == 0) return false
        return messages.removeAll { it.pp.id in ids }
    }

    /**
     * Adds new messages and applies changes to the loaded ones, keeping the pages loaded so far.
     * Returns whether anything changed. Call on the main thread.
     */
    suspend fun refresh(
        contentResolver: ContentResolver,
        address: String,
        title: String,
        engine: PayamakUsabilityProcessorContract
    ): Boolean {
        snapshotFlow { isLoading || isPageLoading }.first { !it }
        try {
            val oldestLoaded = messages.filter { it.pp.id > 0 }.minOfOrNull { it.pp.payamak.received }
            val contact = cachedContact
            var reachedEnd = true
            val stored = withContext(Dispatchers.IO) {
                val (selection, selectionArgs) = buildSelection(contentResolver, address, title)
                val rows = mutableListOf<ReviewableProcessedPayamak>()
                val cursor = contentResolver.query(
                    Uri.parse("content://sms"), smsProjection, selection, selectionArgs, "date desc"
                ) ?: return@withContext null
                cursor.use {
                    val columns = PayamakColumns(cursor)
                    while (cursor.moveToNext()) {
                        val isEnough = if (oldestLoaded == null) rows.size >= firstPageSize
                        else cursor.getLong(columns.dateIndex) < oldestLoaded
                        if (isEnough) {
                            reachedEnd = false
                            break
                        }
                        rows += processFast(cursor, columns, engine, contact)
                    }
                }
                markThreadAsRead(contentResolver, selection, selectionArgs)
                rows
            } ?: return false

            val merged = mergeConversation(messages.toList(), stored)
            if (oldestLoaded == null) hasMore = !reachedEnd
            if (merged == messages.toList()) return false
            messages.clear()
            messages.addAll(merged)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("ThreadConv", "Error refreshing thread", e)
            return false
        }
    }
}
