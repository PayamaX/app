package no1.payamax.utils

import android.content.ContentResolver
import androidx.core.net.toUri
import no1.payamax.contracts.Payamak
import no1.payamax.model.ConversationId
import no1.payamax.modules.payamak.StoredConversation
import no1.payamax.modules.payamak.escapeLike

/** Received and sent messages, including ones being sent or that failed, but no drafts. */
const val CONVERSATION_TYPES_SELECTION =
    "type IN (${Payamak.MESSAGE_TYPE_INBOX}, ${Payamak.MESSAGE_TYPE_SENT}, ${Payamak.MESSAGE_TYPE_OUTBOX}, " +
        "${Payamak.MESSAGE_TYPE_FAILED}, ${Payamak.MESSAGE_TYPE_QUEUED})"

/**
 * Every address under which messages of [conversation] are stored. Sent messages keep the number the
 * way it was typed or saved in the contacts (e.g. "0912 345 6789"), unlike received ones.
 */
fun ContentResolver.addressesOf(conversation: ConversationId): Set<String> {
    val text = conversation.countryCode?.let { conversation.key.removePrefix(it.toString()) } ?: conversation.key
    // Anything may be written between digits. The pattern finds other senders too, which are left out below.
    val pattern = if (text.all { it.isDigit() }) text.toList().joinToString("%") else text.escapeLike()
    val addresses = linkedSetOf<String>()
    query(
        "content://sms".toUri(), arrayOf("address"), "address LIKE ? ESCAPE '\\'", arrayOf("%$pattern%"), null
    )?.use { cursor ->
        while (cursor.moveToNext()) {
            val stored = cursor.getString(0) ?: continue
            if (stored !in addresses && conversation.mayHave(stored)) addresses += stored
        }
    }
    return addresses
}

/** Selects the messages of [conversation], which are stored under [addresses], in the SMS provider. */
internal fun conversationSelection(
    conversation: StoredConversation, addresses: Set<String>
): Pair<String, Array<String>> {
    val addressClause = addresses.joinToString(separator = " OR ") { "address = ?" }
    val notElsewhere = if (conversation.otherIds.isEmpty()) "" else " AND _id NOT IN (${conversation.otherIds.joinToString(",")})"
    return "$CONVERSATION_TYPES_SELECTION AND ($addressClause)$notElsewhere" to addresses.toTypedArray()
}
