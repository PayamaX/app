package no1.payamax.utils

import android.content.ContentResolver
import androidx.core.net.toUri
import no1.payamax.contracts.Payamak

/** Received and sent messages, including ones being sent or that failed, but no drafts. */
const val CONVERSATION_TYPES_SELECTION =
    "type IN (${Payamak.MESSAGE_TYPE_INBOX}, ${Payamak.MESSAGE_TYPE_SENT}, ${Payamak.MESSAGE_TYPE_OUTBOX}, " +
        "${Payamak.MESSAGE_TYPE_FAILED}, ${Payamak.MESSAGE_TYPE_QUEUED})"

/** The last ten digits of a full phone number, however it is written; null for other senders. */
internal fun subscriberDigitsOf(address: String): String? {
    val cleaned = SmsAddressUtils.cleanAddress(address)
    if (cleaned.any { it.isLetter() }) return null
    return cleaned.filter { it.isDigit() }.takeIf { it.length >= 10 }?.takeLast(10)
}

/** The usual spellings of [address] in the SMS provider. */
internal fun commonAddressSpellings(address: String): Set<String> {
    val spellings = linkedSetOf(
        address, SmsAddressUtils.cleanAddress(address), SmsAddressUtils.normalizeSmsDestination(address)
    )
    subscriberDigitsOf(address)?.let { spellings += listOf(it, "0$it", "+98$it", "98$it") }
    return spellings.filterTo(linkedSetOf()) { it.isNotBlank() }
}

/**
 * Every spelling under which messages of [address] are stored. Sent messages keep the number the
 * way it was typed or saved in the contacts (e.g. "0912 345 6789"), unlike received ones.
 */
fun ContentResolver.storedAddressSpellings(address: String): Set<String> {
    val spellings = commonAddressSpellings(address).toMutableSet()
    val digits = subscriberDigitsOf(address) ?: return spellings
    query(
        "content://sms".toUri(), arrayOf("address"),
        "address LIKE ?", arrayOf(digits.toList().joinToString("%", prefix = "%", postfix = "%")), null
    )?.use { cursor ->
        while (cursor.moveToNext()) {
            // The pattern allows anything between the digits, so other numbers may match it too.
            val stored = cursor.getString(0) ?: continue
            if (subscriberDigitsOf(stored) == digits) spellings += stored
        }
    }
    return spellings
}
