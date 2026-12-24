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
	/** Categories of the conversation's latest received message (or of its sent one, if none). */
    val types: List<PayamakUsabilityClass>,
	/** Text in the conversation's last received or last sent message, as in `PayamakEntity.queryable`. */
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
     * Whether [thread] passes this filter. [bodyMatchIds] are the ids of the messages whose
     * queryable text contains [bodyQuery]; they are only read when [bodyQuery] is set.
     */
    fun accepts(thread: PayamakThread, bodyMatchIds: Set<Long>): Boolean =
        thread.latestMessage.pp.activeUsabilityClass in types &&
            queriesMatch(thread, bodyMatchIds)

    private fun queriesMatch(thread: PayamakThread, bodyMatchIds: Set<Long>): Boolean {
        val byOriginator = incomingPayamakOriginatorQuery.isNotBlank()
        val byBody = bodyQuery.isNotBlank()
        if (!byOriginator && !byBody) return true
        return (byOriginator && thread.originatorMatches(incomingPayamakOriginatorQuery)) ||
            (byBody && thread.lastMessagesIn(bodyMatchIds))
    }
}

/** Whether the other party's name, title or number contains [query]. */
fun PayamakThread.originatorMatches(query: String): Boolean {
    val text = query.trim()
    if (text.isEmpty()) return true
    // Numbers are stored in English digits, whatever digits they were typed in.
    val number = text.toEnglishDigits()
    // Names match whatever ي/ی and ك/ک each side was typed with, and with ZWNJ or a space.
    val name = origin.displayable()
    return name.toQueryable().contains(text.toQueryable(), ignoreCase = true) ||
        name.contains(number, ignoreCase = true) ||
        address.contains(number, ignoreCase = true)
}

/** Whether the latest received or the last sent message is one of [ids]. */
fun PayamakThread.lastMessagesIn(ids: Set<Long>): Boolean =
    latestMessage.pp.id in ids || lastSent?.id in ids

/**
 * Conversations of [messages], newest first. [messages] are each conversation's newest received and
 * newest outgoing messages, as `latestPerConversation` gives them; [keyOf] tells which one each is in.
 */
fun conversationsOf(
    messages: List<ProcessedPayamakModel>,
    keyOf: (ProcessedPayamakModel) -> String = { ownConversationOf(it.payamak).key },
): List<PayamakThread> =
    messages.groupBy(keyOf).map { (key, group) ->
        val received = group.filter { !it.payamak.isOutgoing }.maxWithOrNull(newestFirst)
        val outgoing = group.filter { it.payamak.isOutgoing }.maxWithOrNull(newestFirst)
        if (received == null) {
            threadOf(ReviewableProcessedPayamak(outgoing!!, false), key)
        } else {
            val lastSent = outgoing?.payamak?.takeIf { it.received > received.payamak.received }
            threadOf(ReviewableProcessedPayamak(received, false), key, lastSent)
        }
    }.sortedWith(compareByDescending<PayamakThread> { it.newest.received }.thenByDescending { it.newest.id })

/** Newer messages first; of two at the same time, the one stored later. */
private val newestFirst = compareBy<ProcessedPayamakModel>({ it.payamak.received }, { it.id })
