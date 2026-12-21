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

/** Groups messages of one conversation: by contact, else by number, else by sender title. */
fun threadKeyOf(payamak: Payamak): String {
    val origin = payamak.origin
    if (origin.contact != null) {
        return "contact_${origin.contact.id}"
    }
    val numberStr = origin.number?.displayable() ?: ""
    val digits = (numberStr.ifEmpty { (origin.title ?: "") }).filter { it.isDigit() }
    if (digits.length >= 7) {
        return "num_${digits.takeLast(10)}"
    }
    val title = origin.title ?: origin.displayable()
    if (title.isNotBlank()) {
        return "title_${title.trim().lowercase()}"
    }
    return "addr_${payamak.id}"
}

fun threadOf(
    message: ReviewableProcessedPayamak,
    key: String = threadKeyOf(message.pp.payamak),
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
