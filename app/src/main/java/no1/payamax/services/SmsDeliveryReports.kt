package no1.payamax.services

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage
import android.util.Log

/** What a delivery report says about one part of a sent message. */
enum class DeliveryOutcome { DELIVERED, PENDING, FAILED }

/**
 * The outcome of a status report's TP-Status (3GPP TS 23.040): 0x00–0x1F the message reached the
 * recipient, 0x20–0x3F the network is still trying, anything else it gave up.
 */
fun deliveryOutcomeOf(tpStatus: Int): DeliveryOutcome = when (tpStatus) {
    in 0x00..0x1F -> DeliveryOutcome.DELIVERED
    in 0x20..0x3F -> DeliveryOutcome.PENDING
    else -> DeliveryOutcome.FAILED
}

/** Where [DeliveryTracker] keeps what it knows, so reports arriving after the app was closed still count. */
interface DeliveryStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
    fun keys(): Set<String>
}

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

/** A [DeliveryStore] in the app's shared preferences. */
class PreferencesDeliveryStore(private val preferences: SharedPreferences) : DeliveryStore {
    override fun get(key: String): String? = preferences.getString(key, null)
    override fun put(key: String, value: String) = preferences.edit().putString(key, value).apply()
    override fun remove(key: String) = preferences.edit().remove(key).apply()
    override fun keys(): Set<String> = preferences.all.keys

    companion object {
        fun of(context: Context): DeliveryTracker = DeliveryTracker(
            PreferencesDeliveryStore(context.getSharedPreferences("sms_delivery", Context.MODE_PRIVATE))
        )
    }
}

/** Receives the delivery report of each part of a message PaX sent, and stores the message's delivery status. */
class SmsDeliveryReportReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val trackingId = intent.getStringExtra(EXTRA_TRACKING_ID) ?: return
        val pdu = intent.getByteArrayExtra("pdu") ?: return
        val report = try {
            SmsMessage.createFromPdu(pdu, intent.getStringExtra("format"))
        } catch (e: Exception) {
            Log.w(TAG, "Unreadable delivery report", e)
            null
        } ?: return
        val outcome = deliveryOutcomeOf(report.status)
        val decided = synchronized(LOCK) { PreferencesDeliveryStore.of(context).report(trackingId, outcome) } ?: return
        setDeliveryStatus(context, decided.first, decided.second)
    }

    companion object {
        private const val TAG = "SmsDeliveryReport"
        const val EXTRA_TRACKING_ID = "no1.payamax.extra.DELIVERY_TRACKING_ID"
        val LOCK = Any()

        /** Stores [status] (Telephony.Sms.STATUS_*) with the message at [uri]. */
        fun setDeliveryStatus(context: Context, uri: String, status: Int) {
            try {
                context.contentResolver.update(
                    Uri.parse(uri),
                    ContentValues().apply { put(Telephony.Sms.STATUS, status) },
                    null,
                    null
                )
            } catch (e: Exception) {
                Log.e(TAG, "Could not store the delivery status of $uri", e)
            }
        }
    }
}
