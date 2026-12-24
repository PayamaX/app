package no1.payamax.model

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak

/**
 * One conversation. [latestMessage] is the latest received message, which the category and reports
 * are based on; it is a sent one only if nothing was received. [lastSent] is set when the user has
 * sent something after it.
 */
data class PayamakThread(
    val key: String,
    val address: String,
    val origin: Origin,
    val latestMessage: ReviewableProcessedPayamak,
    val messages: List<ReviewableProcessedPayamak> = listOf(latestMessage),
    val messageCount: Int = messages.size,
    val lastSent: Payamak? = null,
) {
    /** The newest message in either direction, which the list shows and is sorted by. */
    val newest: Payamak
        get() = lastSent ?: latestMessage.pp.payamak

    /** Whether the sender, the number or one of the last messages contains [query]; [bodies] checks the messages. */
    fun matchesSearch(query: String, bodies: BodyMatcher = BodyMatcher.inMemory(query)): Boolean {
        if (query.isEmpty()) return true
        return originatorMatches(query) ||
            bodies.matches(latestMessage.pp.payamak) ||
            lastSent?.let { bodies.matches(it) } == true
    }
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

fun threadOf(
    message: ReviewableProcessedPayamak,
    key: String = ownConversationOf(message.pp.payamak).key,
    lastSent: Payamak? = null,
): PayamakThread {
    val origin = message.pp.payamak.origin
    return PayamakThread(
        key = key, address = origin.threadAddress(), origin = origin, latestMessage = message, lastSent = lastSent
    )
}

/** The address to look up or write to the conversation with this origin. */
fun Origin.threadAddress(): String =
    number?.let { if (it.prefix != null) "+${it.prefix}${it.main}" else it.main.toString() }
        ?: (title ?: displayable())
