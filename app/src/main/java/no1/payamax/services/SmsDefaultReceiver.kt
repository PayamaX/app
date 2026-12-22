package no1.payamax.services

import no1.payamax.contracts.cellNumberOrNull
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Contact
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.contracts.cellNumber
import no1.payamax.utils.ContactCache
import org.koin.java.KoinJavaComponent

/**
 * Broadcast receiver handling incoming SMS when PayamaX is the default SMS app.
 * Persists incoming messages to the Android SMS Inbox, classifies them, saves them to PaX's own store
 * and shows a system notification only for Important and Usable messages (never Unknown or Spam).
 */
class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return

        val smsMessages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (smsMessages.isNullOrEmpty()) return

        val appContext = context.applicationContext
        // The SIM the message came in on. Without it, Android stamps the default SMS SIM on it.
        val subId = subscriptionIdOf(appContext, intent)
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Group multipart SMS PDUs by sender address in arrival order
                data class AssembledSms(
                    val address: String,
                    val bodyBuilder: StringBuilder,
                    var timestamp: Long,
                    val serviceCenter: String?
                )

                val grouped = LinkedHashMap<String, AssembledSms>()
                for (sms in smsMessages) {
                    val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: continue
                    val bodyPart = sms.messageBody ?: ""
                    val timestamp = sms.timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
                    val existing = grouped[sender]
                    if (existing == null) {
                        grouped[sender] = AssembledSms(
                            address = sender,
                            bodyBuilder = StringBuilder(bodyPart),
                            timestamp = timestamp,
                            serviceCenter = sms.serviceCenterAddress
                        )
                    } else {
                        existing.bodyBuilder.append(bodyPart)
                        if (timestamp > existing.timestamp) {
                            existing.timestamp = timestamp
                        }
                    }
                }

                val rankedOriginProcessor = try {
                    KoinJavaComponent.get<RankedOriginProcessor>(RankedOriginProcessor::class.java)
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to resolve RankedOriginProcessor", e)
                    null
                }
                try {
                    rankedOriginProcessor?.ensureLoaded()
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to refresh ranked origins cache", e)
                }

                val engine = try {
                    KoinJavaComponent.get<PayamakUsabilityProcessorContract>(PayamakUsabilityProcessorContract::class.java)
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to resolve PayamakUsabilityProcessorContract", e)
                    null
                }

                val store = try {
                    KoinJavaComponent.get<PayamakStoreContract>(PayamakStoreContract::class.java)
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to resolve PayamakStoreContract", e)
                    null
                }

                for (assembled in grouped.values) {
                    val address = assembled.address
                    val fullBody = assembled.bodyBuilder.toString()
                    val timestamp = assembled.timestamp

                    // 1. Persist to Android Telephony Inbox (mandatory responsibility of default SMS app)
                    val insertedId = insertIncomingSmsToInbox(
                        context = appContext,
                        address = address,
                        body = fullBody,
                        timestamp = timestamp,
                        serviceCenter = assembled.serviceCenter,
                        subId = subId
                    )

                    // 2. Classify message with PayamaX usability engine
                    val contactInfo = if (address.isNotBlank()) {
                        ContactCache.getContact(address, appContext.contentResolver)
                    } else {
                        null
                    }
                    val payamak = receivedPayamak(insertedId ?: timestamp, address, contactInfo, fullBody, timestamp, subId)

                    // Null if it could not be classified.
                    val usability = try {
                        engine?.detect(payamak)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error running usability detection on incoming SMS", e)
                        null
                    }
                    val usabilityClass = usability?.clazz

                    // 3. Save to PaX's own store. Otherwise the next sync does, from the Inbox.
                    if (insertedId != null && usability != null) {
                        try {
                            store?.save(payamak, usability)
                        } catch (e: Exception) {
                            Log.e(TAG, "Unable to save incoming SMS", e)
                        }
                    }

                    Log.d(
                        TAG,
                        "Incoming SMS from '$address' classified as $usabilityClass (notify=${SmsNotificationManager.shouldNotify(usabilityClass)})"
                    )

                    // 4. Show OS notification (not for Unknown and Spam)
                    SmsNotificationManager.showIncomingSmsNotification(
                        context = appContext,
                        address = address,
                        displayName = payamak.origin.displayable(),
                        body = fullBody,
                        timestamp = timestamp,
                        usabilityClass = usabilityClass
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process delivered SMS", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    /** Returns the id Android gave the message; null if it could not be stored. */
    private fun insertIncomingSmsToInbox(
        context: Context,
        address: String,
        body: String,
        timestamp: Long,
        serviceCenter: String?,
        subId: Int
    ): Long? {
        return try {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestamp)
                put(Telephony.Sms.DATE_SENT, timestamp)
                put(Telephony.Sms.READ, 0)
                put(Telephony.Sms.SEEN, 0)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
                if (!serviceCenter.isNullOrBlank()) {
                    put(Telephony.Sms.SERVICE_CENTER, serviceCenter)
                }
                if (subId >= 0) {
                    put(Telephony.Sms.SUBSCRIPTION_ID, subId)
                }
            }
            val uri = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
            uri?.lastPathSegment?.toLongOrNull()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to insert incoming SMS into Inbox provider", e)
            null
        }
    }

    /** The subscription id of the SIM that received the message in [intent]; -1 if it doesn't say. */
    private fun subscriptionIdOf(context: Context, intent: Intent): Int = subscriptionIdFrom(
        extra = { key -> if (intent.hasExtra(key)) intent.getIntExtra(key, -1) else null },
        subscriptionOfSlot = { slot ->
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> SubscriptionManager.getSubscriptionId(slot)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    @Suppress("DEPRECATION")
                    context.getSystemService(SubscriptionManager::class.java)?.getSubscriptionIds(slot)?.firstOrNull() ?: -1
                else -> -1
            }
        }
    )

    companion object {
        private const val TAG = "SmsDeliverReceiver"
    }
}

/** A message that just arrived from [address]: unread, and received on the SIM with [subId]. */
internal fun receivedPayamak(
    id: Long, address: String, contact: Contact?, body: String, timestamp: Long, subId: Int
): Payamak {
    val number = address.cellNumberOrNull()
    return Payamak(
        id = id,
        received = timestamp,
        origin = Origin(number, if (number == null) address else null, contact),
        body = body,
        type = Payamak.MESSAGE_TYPE_INBOX,
        read = false,
        subId = subId
    )
}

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
