package no1.payamax.services

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import no1.payamax.contracts.Contact
import no1.payamax.contracts.Payamak
import no1.payamax.utils.originOf

/** A message that just arrived from [address]: unread, and received on the SIM with [subId]. */
internal fun receivedPayamak(
    id: Long, address: String, contact: Contact?, body: String, timestamp: Long, subId: Int
): Payamak = Payamak(
    id = id,
    received = timestamp,
    origin = originOf(address, contact),
    body = body,
    type = Payamak.MESSAGE_TYPE_INBOX,
    read = false,
    subId = subId,
    address = address
)

/**
 * The subscription id of the receiving SIM, from a delivered SMS intent's [extra]s: the subscription
 * itself if given, else the one in the given SIM slot (via [subscriptionOfSlot]); -1 if neither is known.
 */
internal fun subscriptionIdFrom(extra: (String) -> Int?, subscriptionOfSlot: (Int) -> Int): Int {
    for (key in SUBSCRIPTION_EXTRAS) {
        val subId = extra(key)
        if (subId != null && subId >= 0) return subId
    }
    for (key in SLOT_EXTRAS) {
        val slot = extra(key)
        if (slot != null && slot >= 0) {
            val subId = subscriptionOfSlot(slot)
            if (subId >= 0) return subId
        }
    }
    return -1
}

/** SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, and the older names phones still use. */
private val SUBSCRIPTION_EXTRAS = listOf("android.telephony.extra.SUBSCRIPTION_INDEX", "subscription", "subscription_id")

/** SubscriptionManager.EXTRA_SLOT_INDEX, and the older names phones still use. */
private val SLOT_EXTRAS = listOf("android.telephony.extra.SLOT_INDEX", "slot", "slot_id")

/**
 * Required broadcast receiver to handle incoming WAP PUSH / MMS when set as the default SMS app.
 */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        // MMS push placeholder
    }
}

/**
 * Required headless SMS service to respond to quick-response actions from external apps/wearables.
 */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
