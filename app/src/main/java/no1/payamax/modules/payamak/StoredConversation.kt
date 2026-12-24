package no1.payamax.modules.payamak

import no1.payamax.model.ConversationId
import no1.payamax.model.conversationIdOf

/**
 * A conversation and which stored messages are in it. [otherIds] are messages of the same number
 * without a country code that are in another conversation.
 */
data class StoredConversation(
    val id: ConversationId,
    val messageIds: Set<Long>,
    val otherIds: Set<Long>,
) {
    /**
     * Whether the SMS provider's message [messageId] of [address] is in this conversation. One that
     * isn't stored yet is only if its address alone says so.
     */
    fun contains(messageId: Long, address: String): Boolean {
        if (messageId in otherIds || !id.mayHave(address)) return false
        return messageId in messageIds || conversationIdOf(address) == id
    }
}
