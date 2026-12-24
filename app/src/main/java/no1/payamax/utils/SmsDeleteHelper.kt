package no1.payamax.utils

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no1.payamax.model.PayamakThread
import no1.payamax.model.UNKNOWN_CONVERSATION_PREFIX
import no1.payamax.modules.payamak.PayamakStoreContract

data class SmsDeleteResult(
    val deletedSmsCount: Int,
    val deletedThreadKeys: Set<String>,
    val deletedRawAddresses: Set<String>
)

object SmsDeleteHelper {

    private fun deleteByIds(contentResolver: ContentResolver, ids: Collection<Long>): Int =
        ids.chunked(200).sumOf { chunk ->
            val placeholders = chunk.joinToString(separator = ",") { "?" }
            val args = chunk.map { it.toString() }.toTypedArray()
            contentResolver.delete(Uri.parse("content://sms"), "_id IN ($placeholders)", args)
        }

    /** Deletes only the messages with these [ids]; returns how many were deleted, 0 if it failed. */
    suspend fun deleteMessages(contentResolver: ContentResolver, ids: Collection<Long>): Int =
        withContext(Dispatchers.IO) {
            try {
                deleteByIds(contentResolver, ids)
            } catch (e: Exception) {
                Log.e("SmsDeleteHelper", "Failed to delete selected SMS messages", e)
                0
            }
        }

    /** Deletes the messages of [threadsToDelete] and of no other conversation. */
    suspend fun deleteSelectedThreads(
        contentResolver: ContentResolver,
        store: PayamakStoreContract,
        threadsToDelete: List<PayamakThread>
    ): SmsDeleteResult = withContext(Dispatchers.IO) {
        if (threadsToDelete.isEmpty()) {
            return@withContext SmsDeleteResult(0, emptySet(), emptySet())
        }

        val threadKeys = threadsToDelete.mapTo(LinkedHashSet()) { it.key }
        val (withoutSender, withSender) = threadsToDelete.partition { it.key.startsWith(UNKNOWN_CONVERSATION_PREFIX) }
        val messagesWithoutSender = withoutSender.mapTo(HashSet()) { it.latestMessage.pp.id }
        val conversations = withSender.map { store.conversationOf(it.address, it.key) }

        val smsUri = Uri.parse("content://sms")
        val idsToDelete = ArrayList<Long>()
        val matchedRawAddresses = LinkedHashSet<String>()

        try {
            contentResolver.query(
                smsUri,
                arrayOf("_id", "address"),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex("_id")
                val addrIdx = cursor.getColumnIndex("address")
                if (idIdx >= 0 && cursor.moveToFirst()) {
                    do {
                        val id = cursor.getLong(idIdx)
                        val rawAddr = if (addrIdx >= 0) (cursor.getString(addrIdx) ?: "") else ""
                        val isMatch = if (rawAddr.isBlank()) id in messagesWithoutSender
                        else conversations.any { it.contains(id, rawAddr) }

                        if (isMatch) {
                            idsToDelete.add(id)
                            if (rawAddr.isNotEmpty()) {
                                matchedRawAddresses.add(rawAddr)
                            }
                        }
                    } while (cursor.moveToNext())
                }
            }

            val totalDeleted = deleteByIds(contentResolver, idsToDelete)

            SmsDeleteResult(
                deletedSmsCount = totalDeleted,
                deletedThreadKeys = threadKeys,
                deletedRawAddresses = matchedRawAddresses
            )
        } catch (e: Exception) {
            Log.e("SmsDeleteHelper", "Failed to delete selected SMS threads", e)
            SmsDeleteResult(0, emptySet(), emptySet())
        }
    }
}
