package no1.payamax.utils

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no1.payamax.model.PayamakThread

data class SmsDeleteResult(
    val deletedSmsCount: Int,
    val deletedThreadKeys: Set<String>,
    val deletedRawAddresses: Set<String>
)

object SmsDeleteHelper {

    private fun buildCandidateAddresses(thread: PayamakThread): Set<String> {
        val candidates = linkedSetOf<String>()
        val rawAddr = thread.address
        val title = thread.origin.title ?: ""
        val displayable = thread.origin.displayable()

        fun addVariants(input: String) {
            if (input.isBlank()) return
            candidates.add(input.trim().lowercase())
            val cleaned = SmsAddressUtils.cleanAddress(input)
            if (cleaned.isNotBlank()) {
                candidates.add(cleaned.lowercase())
                val normalized = SmsAddressUtils.normalizeSmsDestination(input)
                if (normalized.isNotBlank()) {
                    candidates.add(normalized.lowercase())
                }
                val digitsOnly = cleaned.filter { it.isDigit() }
                if (!cleaned.any { it.isLetter() }) {
                    if (digitsOnly.length >= 10) {
                        val last10 = digitsOnly.takeLast(10)
                        candidates.add(last10)
                        candidates.add("0$last10")
                        candidates.add("+98$last10")
                        candidates.add("98$last10")
                    } else if (digitsOnly.length >= 4) {
                        candidates.add(digitsOnly)
                        candidates.add("+98$digitsOnly")
                        candidates.add("98$digitsOnly")
                    }
                }
            }
        }

        addVariants(rawAddr)
        addVariants(title)
        if (thread.origin.contact == null) {
            addVariants(displayable)
        }
        thread.origin.number?.let { num ->
            addVariants(num.main.toString())
            if (num.prefix != null) {
                addVariants("+${num.prefix}${num.main}")
                addVariants("${num.prefix}${num.main}")
            }
        }
        return candidates
    }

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

    suspend fun deleteSelectedThreads(
        contentResolver: ContentResolver,
        threadsToDelete: List<PayamakThread>
    ): SmsDeleteResult = withContext(Dispatchers.IO) {
        if (threadsToDelete.isEmpty()) {
            return@withContext SmsDeleteResult(0, emptySet(), emptySet())
        }

        val allCandidates = HashSet<String>()
        val explicitIds = HashSet<Long>()
        val threadKeys = LinkedHashSet<String>()

        for (thread in threadsToDelete) {
            threadKeys.add(thread.key)
            explicitIds.add(thread.latestMessage.pp.id)
            allCandidates.addAll(buildCandidateAddresses(thread))
        }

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
                        val rawLower = rawAddr.trim().lowercase()
                        val cleanedLower = SmsAddressUtils.cleanAddress(rawAddr).lowercase()

                        val isMatch = explicitIds.contains(id) ||
                            (rawLower.isNotEmpty() && allCandidates.contains(rawLower)) ||
                            (cleanedLower.isNotEmpty() && allCandidates.contains(cleanedLower))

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
