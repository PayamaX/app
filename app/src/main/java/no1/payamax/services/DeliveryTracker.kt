package no1.payamax.services

import android.provider.Telephony

/**
 * Follows the delivery reports of sent messages, which come one per part and possibly long after
 * sending, and works out the delivery status (Telephony.Sms.STATUS_*) of each stored message:
 * delivered once every part is, failed as soon as one part fails.
 */
class DeliveryTracker(private val store: DeliveryStore, private val now: () -> Long = System::currentTimeMillis) {

    /** Starts following [trackingId], a message of [parts] parts about to be sent. */
    fun expect(trackingId: String, parts: Int) {
        forgetOlderThan(now() - MAX_AGE_MILLIS)
        store.put(PARTS + trackingId, parts.coerceAtLeast(1).toString())
        store.put(DELIVERED + trackingId, "0")
        store.put(SINCE + trackingId, now().toString())
    }

    /**
     * Records that [trackingId] is stored at [uri]; returns the status to store with it now: pending
     * until its reports are in, or what reports that came early already decided.
     */
    fun stored(trackingId: String, uri: String): Int {
        if (store.get(PARTS + trackingId) == null) return Telephony.Sms.STATUS_NONE
        store.put(URI + trackingId, uri)
        return decided(trackingId)?.second ?: Telephony.Sms.STATUS_PENDING
    }

    /** Records a report on one part; returns the message's uri and its final status once decided. */
    fun report(trackingId: String, outcome: DeliveryOutcome): Pair<String, Int>? {
        if (store.get(PARTS + trackingId) == null) return null
        when (outcome) {
            DeliveryOutcome.DELIVERED -> {
                val delivered = store.get(DELIVERED + trackingId)?.toIntOrNull() ?: 0
                store.put(DELIVERED + trackingId, (delivered + 1).toString())
            }
            DeliveryOutcome.FAILED -> store.put(FAILED + trackingId, "1")
            DeliveryOutcome.PENDING -> return null // Another report follows.
        }
        return decided(trackingId)
    }

    /** Stops following [trackingId], e.g. when it could not be sent. */
    fun forget(trackingId: String) {
        for (prefix in PREFIXES) store.remove(prefix + trackingId)
    }

    /** The uri and final status of [trackingId] if both are known, forgetting it then. */
    private fun decided(trackingId: String): Pair<String, Int>? {
        val parts = store.get(PARTS + trackingId)?.toIntOrNull() ?: return null
        val status = when {
            store.get(FAILED + trackingId) != null -> Telephony.Sms.STATUS_FAILED
            (store.get(DELIVERED + trackingId)?.toIntOrNull() ?: 0) >= parts -> Telephony.Sms.STATUS_COMPLETE
            else -> return null
        }
        val uri = store.get(URI + trackingId) ?: return null
        forget(trackingId)
        return uri to status
    }

    /** Messages whose reports never came: some carriers send none. */
    private fun forgetOlderThan(time: Long) {
        store.keys().filter { it.startsWith(SINCE) }.forEach { key ->
            if ((store.get(key)?.toLongOrNull() ?: 0L) < time) forget(key.removePrefix(SINCE))
        }
    }

    private companion object {
        const val PARTS = "parts:"
        const val DELIVERED = "delivered:"
        const val FAILED = "failed:"
        const val URI = "uri:"
        const val SINCE = "since:"
        val PREFIXES = listOf(PARTS, DELIVERED, FAILED, URI, SINCE)
        const val MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}