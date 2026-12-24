package no1.payamax.model

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak

/** One conversation. [lastPayamak] is its newest message, whether received or sent. */
data class Conversation(
    val key: String,
    val lastPayamak: ReviewableProcessedPayamak,
) {
    val origin: Origin
        get() = lastPayamak.pp.payamak.origin
}

/**
 * The conversation [payamak] belongs to by itself. The stored messages know better, see
 * [no1.payamax.modules.payamak.PayamakStoreContract]: there, a number without a country code is matched with the others.
 */
fun ownConversationOf(payamak: Payamak): ConversationId =
    payamak.origin.number?.conversationId()
        ?: conversationIdOf(payamak.origin.title.orEmpty()).takeIf { it.key.isNotEmpty() }
        ?: ConversationId("$UNKNOWN_CONVERSATION_PREFIX${payamak.id}", null)

/** Starts the key of a message without a sender, which is a conversation of its own. */
const val UNKNOWN_CONVERSATION_PREFIX = "unknown_"

fun conversationOf(
    message: ReviewableProcessedPayamak,
    key: String = ownConversationOf(message.pp.payamak).key,
): Conversation = Conversation(key, message)
