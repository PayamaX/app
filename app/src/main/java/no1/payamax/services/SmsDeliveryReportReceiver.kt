package no1.payamax.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsMessage
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import no1.payamax.modules.payamak.PayamakStoreContract
import org.koin.java.KoinJavaComponent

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
        val id = Uri.parse(decided.first).lastPathSegment?.toLongOrNull() ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                KoinJavaComponent.get<PayamakStoreContract>(PayamakStoreContract::class.java).setDeliveryStatus(id, decided.second)
            } catch (e: Exception) {
                Log.e(TAG, "Could not store the delivery status of message $id", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsDeliveryReport"
        const val EXTRA_TRACKING_ID = "no1.payamax.extra.DELIVERY_TRACKING_ID"
        val LOCK = Any()
    }
}
