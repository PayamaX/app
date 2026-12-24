package no1.payamax.model

import no1.payamax.contracts.CellNumber
import no1.payamax.contracts.cellNumberOrNull
import no1.payamax.utils.SmsAddressUtils

/**
 * Identifies a conversation. [key] is the other party's number, with its country code but without
 * "+" ("989123456789") if [countryCode] is known; otherwise the number as it came, or the title.
 */
data class ConversationId(val key: String, val countryCode: Int?) {
    /**
     * The number to write to. Without a country code that is [written], an address of the conversation
     * as someone wrote it, because the key lacks its leading 0.
     */
    fun numberToDial(written: String?): String = if (countryCode != null) "+$key" else written ?: key
}

private val numericAddress = Regex("""\+?\d+""")

/** The conversation [address] belongs to by itself, i.e. without looking at other messages. */
fun conversationIdOf(address: String): ConversationId {
    // Sent messages keep the number as it was typed, such as "0912 345 6789".
    val cleaned = SmsAddressUtils.cleanAddress(address)
    val number = if (numericAddress.matches(cleaned)) cleaned.cellNumberOrNull() else null
    return number?.conversationId() ?: ConversationId(address.trim().lowercase(), null)
}

fun CellNumber.conversationId(): ConversationId = ConversationId("${prefix ?: ""}$main", prefix)

/** The country code of a SIM's own [number]; null if it isn't known. */
fun countryCodeOfSim(number: String?): Int? = number?.let { SmsAddressUtils.cleanAddress(it).cellNumberOrNull()?.prefix }

/**
 * Finds the conversations that numbers without a country code belong to.
 *
 * [unresolved] are those numbers, each with the numbers of the SIMs its messages went through, oldest
 * message first; [known] are the conversations with a country code. The result has the
 * conversation to join by number:
 * - the one that is the same number with a country code, if there is exactly one;
 * - with several, none, as it can't be told which;
 * - without any, the number with the country code of the first SIM whose number is known, if any.
 */
fun resolveConversations(
    unresolved: Map<String, List<String?>>,
    known: Collection<ConversationId>,
): Map<String, ConversationId> = buildMap {
    // Only a country code may precede the number: 7071 is not the sender +98 912 123 7071.
    val byMain = known.groupBy { it.key.removePrefix(it.countryCode.toString()) }
    for ((number, simNumbers) in unresolved) {
        val same = byMain[number].orEmpty().distinct()
        val id = when (same.size) {
            0 -> simNumbers.firstNotNullOfOrNull(::countryCodeOfSim)?.let { ConversationId("$it$number", it) }
            1 -> same.single()
            else -> null
        }
        if (id != null) put(number, id)
    }
}
