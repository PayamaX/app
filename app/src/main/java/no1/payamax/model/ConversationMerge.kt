package no1.payamax.model

/** Clock difference allowed between a message being sent here and its stored copy. */
private const val SENT_COPY_TOLERANCE_MILLIS = 5_000L

/**
 * Brings the messages of an open conversation up to date. [stored] are the messages now in the SMS
 * provider, newest first and without gaps; [current] ones older than those are kept.
 *
 * Messages sent from this screen have negative ids until the provider has a copy, which then
 * replaces them.
 */
fun mergeConversation(
    current: List<ReviewableProcessedPayamak>,
    stored: List<ReviewableProcessedPayamak>,
): List<ReviewableProcessedPayamak> {
    val currentById = current.associateBy { it.pp.id }
    val storedIds = stored.mapTo(HashSet()) { it.pp.id }

    val updated = stored.map { row ->
        val known = currentById[row.pp.id]
        // A delivery report changes only the status.
        val isUnchanged = known?.pp?.payamak?.type == row.pp.payamak.type && known?.sendStatus == row.sendStatus
        // A failed message being sent again stays as it is until that is done.
        val isRetrying = known?.sendStatus == SmsSendStatus.SENDING && row.sendStatus == SmsSendStatus.FAILED
        if (known != null && (isUnchanged || isRetrying)) known else row
    }
    val oldestStored = stored.lastOrNull()?.pp?.payamak?.received
    val older = current.filter {
        it.pp.id > 0 && it.pp.id !in storedIds && oldestStored != null && it.pp.payamak.received < oldestStored
    }
    val newlySent = stored.filterTo(mutableListOf()) { it.pp.payamak.isOutgoing && it.pp.id !in currentById }
    val notStoredYet = current.filter { message ->
        if (message.pp.id > 0) return@filter false
        val sent = message.pp.payamak
        val copy = newlySent.indexOfLast {
            it.pp.payamak.body.trim() == sent.body &&
                it.pp.payamak.received >= sent.received - SENT_COPY_TOLERANCE_MILLIS
        }
        if (copy >= 0) newlySent.removeAt(copy)
        copy < 0
    }
    return (notStoredYet + updated + older).sortedByDescending { it.pp.payamak.received }
}
