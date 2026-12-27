package no1.payamax.services

import no1.payamax.contracts.Payamak
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.utils.ContactCache
import no1.payamax.utils.SmsAddressUtils
import no1.payamax.utils.originOf
import org.koin.java.KoinJavaComponent
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

object SmsSenderService {

    private const val TAG = "SmsSenderService"
    private const val SEND_TIMEOUT_MS = 30_000L
    private val requestCounter = AtomicInteger(1000)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun sendSms(
        context: Context,
        destinationAddress: String,
        body: String,
        /** The SIM to send through, as a subscription id; the phone's default if none. */
        subId: Int = Payamak.NO_SIM,
        onResult: (success: Boolean, errorMessage: String?) -> Unit
    ) {
        val normalizedDest = SmsAddressUtils.normalizeSmsDestination(destinationAddress)
        if (!SmsAddressUtils.canReplyToAddress(normalizedDest)) {
            onResult(false, "Invalid destination address")
            return
        }
        if (body.isBlank()) {
            onResult(false, "Empty message")
            return
        }

        val appContext = context.applicationContext
        val smsManager = getSmsManager(appContext, subId)
        if (smsManager == null) {
            onResult(false, "SmsManager unavailable")
            return
        }

        try {
            val parts = smsManager.divideMessage(body)
            val totalParts = parts.size.coerceAtLeast(1)
            val requestId = requestCounter.incrementAndGet()
            val action = "${appContext.packageName}.SMS_SENT_$requestId"

            // Delivery reports can only be stored by the default SMS app, which stores the message itself.
            val tracksDelivery = no1.payamax.utils.DefaultPayamakAppHelper.isDefaultPayamakApp(appContext)
            val trackingId = UUID.randomUUID().toString()
            if (tracksDelivery) {
                synchronized(SmsDeliveryReportReceiver.LOCK) {
                    PreferencesDeliveryStore.of(appContext).expect(trackingId, totalParts)
                }
            }

            val completed = AtomicBoolean(false)
            val remainingParts = AtomicInteger(totalParts)
            val anyFailed = AtomicBoolean(false)
            val mainHandler = Handler(Looper.getMainLooper())

            lateinit var receiver: BroadcastReceiver
            val timeoutRunnable = Runnable {
                if (completed.compareAndSet(false, true)) {
                    try {
                        appContext.unregisterReceiver(receiver)
                    } catch (_: Exception) {
                    }
                    // On some OEMs the sent broadcast may not arrive even after sending.
                    // If no part reported failure, treat timeout as sent only when modem accepted it,
                    // otherwise report failure if any error occurred.
                    if (anyFailed.get()) stopTracking(appContext, tracksDelivery, trackingId)
                    onResult(!anyFailed.get(), if (anyFailed.get()) "SMS send failed" else null)
                }
            }

            receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (resultCode != Activity.RESULT_OK) {
                        anyFailed.set(true)
                        Log.w(TAG, "SMS part failed with resultCode=$resultCode")
                    }
                    if (remainingParts.decrementAndGet() <= 0) {
                        if (completed.compareAndSet(false, true)) {
                            mainHandler.removeCallbacks(timeoutRunnable)
                            try {
                                appContext.unregisterReceiver(this)
                            } catch (_: Exception) {
                            }
                            val failed = anyFailed.get()
                            if (!failed && no1.payamax.utils.DefaultPayamakAppHelper.isDefaultPayamakApp(appContext)) {
                                persistSentSms(appContext, normalizedDest, body, subId, trackingId.takeIf { tracksDelivery })
                            } else {
                                stopTracking(appContext, tracksDelivery, trackingId)
                            }
                            onResult(!failed, if (failed) "Failed to send SMS (code $resultCode)" else null)
                        }
                    }
                }
            }

            ContextCompat.registerReceiver(
                appContext,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            mainHandler.postDelayed(timeoutRunnable, SEND_TIMEOUT_MS)

            val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            fun deliveryIntent(index: Int): PendingIntent? {
                if (!tracksDelivery) return null
                val intent = Intent(appContext, SmsDeliveryReportReceiver::class.java)
                    .putExtra(SmsDeliveryReportReceiver.EXTRA_TRACKING_ID, trackingId)
                // Android adds the report itself to the intent, so it must stay mutable.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                return PendingIntent.getBroadcast(appContext, requestId * 100 + index, intent, flags)
            }

            if (parts.size > 1) {
                val sentIntents = ArrayList<PendingIntent>(parts.size)
                for (index in parts.indices) {
                    val sentIntent = PendingIntent.getBroadcast(
                        appContext,
                        requestId * 100 + index,
                        Intent(action).setPackage(appContext.packageName),
                        pendingIntentFlags
                    )
                    sentIntents.add(sentIntent)
                }
                val deliveryIntents = if (tracksDelivery) ArrayList(parts.indices.map { deliveryIntent(it) }) else null
                smsManager.sendMultipartTextMessage(
                    normalizedDest,
                    null,
                    parts,
                    sentIntents,
                    deliveryIntents
                )
            } else {
                val sentIntent = PendingIntent.getBroadcast(
                    appContext,
                    requestId,
                    Intent(action).setPackage(appContext.packageName),
                    pendingIntentFlags
                )
                smsManager.sendTextMessage(
                    normalizedDest,
                    null,
                    body,
                    sentIntent,
                    deliveryIntent(0)
                )
            }
        } catch (e: SecurityException) {
            // A send that failed to start reports nothing; leaving tracking to expire is harmless.
            Log.e(TAG, "Missing SEND_SMS permission", e)
            onResult(false, e.message)
        } catch (e: Exception) {
            Log.e(TAG, "Error sending SMS to $normalizedDest", e)
            onResult(false, e.message)
        }
    }

    private fun stopTracking(context: Context, tracksDelivery: Boolean, trackingId: String) {
        if (!tracksDelivery) return
        synchronized(SmsDeliveryReportReceiver.LOCK) { PreferencesDeliveryStore.of(context).forget(trackingId) }
    }

    /** Stores the sent message; with a [trackingId], also its delivery status, which reports update later. */
    private fun persistSentSms(context: Context, destination: String, body: String, subId: Int, trackingId: String?) {
        scope.launch {
            try {
                val sentAt = System.currentTimeMillis()
                val values = android.content.ContentValues().apply {
                    put(android.provider.Telephony.Sms.ADDRESS, destination)
                    put(android.provider.Telephony.Sms.BODY, body)
                    put(android.provider.Telephony.Sms.DATE, sentAt)
                    put(android.provider.Telephony.Sms.READ, 1)
                    put(android.provider.Telephony.Sms.SEEN, 1)
                    put(android.provider.Telephony.Sms.TYPE, android.provider.Telephony.Sms.MESSAGE_TYPE_SENT)
                    if (subId >= 0) put(android.provider.Telephony.Sms.SUBSCRIPTION_ID, subId)
                }
                val uri = context.contentResolver.insert(android.provider.Telephony.Sms.Sent.CONTENT_URI, values)
                val id = uri?.lastPathSegment?.toLongOrNull()
                if (id == null) {
                    if (trackingId != null) stopTracking(context, true, trackingId)
                    return@launch
                }
                val store = KoinJavaComponent.get<PayamakStoreContract>(PayamakStoreContract::class.java)
                val origin = originOf(destination, ContactCache.getContact(destination, context.contentResolver))
                store.add(Payamak(id, sentAt, origin, body, Payamak.MESSAGE_TYPE_SENT, true, subId, destination))
                if (trackingId != null) {
                    // Reports only have an effect from here on, when there is a message to store them with.
                    val status = synchronized(SmsDeliveryReportReceiver.LOCK) {
                        PreferencesDeliveryStore.of(context).stored(trackingId, uri.toString())
                    }
                    store.setDeliveryStatus(id, status)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to store sent SMS", e)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun getSmsManager(context: Context, subId: Int): SmsManager? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(SmsManager::class.java)
            if (subId >= 0) manager?.createForSubscriptionId(subId) else manager
        } else {
            if (subId >= 0) SmsManager.getSmsManagerForSubscriptionId(subId) else SmsManager.getDefault()
        }
    }
}
