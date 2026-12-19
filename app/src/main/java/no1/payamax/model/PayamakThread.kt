package no1.payamax.model

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak

data class PayamakThread(
    val key: String,
    val address: String,
    val origin: Origin,
    val latestMessage: ReviewableProcessedPayamak,
    val messages: List<ReviewableProcessedPayamak> = listOf(latestMessage),
    val messageCount: Int = messages.size
)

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

fun threadOf(message: ReviewableProcessedPayamak, key: String = threadKeyOf(message.pp.payamak)): PayamakThread {
    val origin = message.pp.payamak.origin
    val address = origin.number?.let { if (it.prefix != null) "+${it.prefix}${it.main}" else it.main.toString() }
        ?: (origin.title ?: origin.displayable())
    return PayamakThread(key = key, address = address, origin = origin, latestMessage = message)
}
