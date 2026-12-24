package no1.payamax.model

import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.utils.toEnglishDigits
import no1.payamax.utils.toQueryable

/**
 * Which conversations a list shows. Every filter that is set must match; empty ones match all.
 * [bodyQuery] and [incomingPayamakOriginatorQuery] count as one: if both are set, either may match,
 * so a search sets both to the typed text.
 *
 * Only [types], [bodyQuery] and [incomingPayamakOriginatorQuery] are supported so far; the others are
 * ignored.
 */
data class PayamaksFilter(
	/** Categories of the conversation's last message. */
    val types: List<PayamakUsabilityClass>,
	/** Text in any message of the conversation, as in `PayamakEntity.queryable`. */
    val bodyQuery: String = "",
	/** Text in the other party's name, title or number. */
    val incomingPayamakOriginatorQuery: String = "",
	/** Only conversations with a contact; not supported yet. */
    val incomingPayamakOriginatorContact: Boolean = false,
	/** Label of this phone's SIM the messages went through; not supported yet. */
    val outcomingSimLabel: String = "",
	/** Number of this phone's SIM the messages went through; not supported yet. */
    val outcomingSimNumber: String = "",
	/** Id of this phone's SIM the messages went through; not supported yet. */
    val outcomingSimId: String = "",
) {
    /**
     * Whether [conversation] passes this filter. [bodyMatchKeys] are the keys of the conversations
     * with a message whose queryable text contains [bodyQuery]; only read when [bodyQuery] is set.
     */
    fun accepts(conversation: Conversation, bodyMatchKeys: Set<String>): Boolean =
        conversation.lastPayamak.pp.activeUsabilityClass in types &&
            queriesMatch(conversation, bodyMatchKeys)

    private fun queriesMatch(conversation: Conversation, bodyMatchKeys: Set<String>): Boolean {
        val byOriginator = incomingPayamakOriginatorQuery.isNotBlank()
        val byBody = bodyQuery.isNotBlank()
        if (!byOriginator && !byBody) return true
        return (byOriginator && conversation.originatorMatches(incomingPayamakOriginatorQuery)) ||
            (byBody && conversation.key in bodyMatchKeys)
    }
}

/** Whether the other party's name, title or number contains [query]. */
fun Conversation.originatorMatches(query: String): Boolean {
    val text = query.trim()
    if (text.isEmpty()) return true
    // Numbers are stored in English digits, whatever digits they were typed in.
    val number = text.toEnglishDigits()
    // Names match whatever ي/ی and ك/ک each side was typed with, and with ZWNJ or a space.
    val name = origin.displayable()
    return name.toQueryable().contains(text.toQueryable(), ignoreCase = true) ||
        name.contains(number, ignoreCase = true) ||
        (origin.number != null && number != "+" && key.contains(number.removePrefix("+")))
}

/**
 * Conversations of [messages], newest first; [keyOf] tells which one each is in.
 */
fun conversationsOf(
    messages: List<ProcessedPayamakModel>,
    keyOf: (ProcessedPayamakModel) -> String = { ownConversationOf(it.payamak).key },
): List<Conversation> =
    messages.groupBy(keyOf).map { (key, group) ->
        conversationOf(ReviewableProcessedPayamak(group.maxWith(newestFirst), false), key)
    }.sortedWith { a, b -> newestFirst.compare(b.lastPayamak.pp, a.lastPayamak.pp) }

/** Newer messages first; of two at the same time, the one stored later. */
private val newestFirst = compareBy<ProcessedPayamakModel>({ it.payamak.received }, { it.id })
