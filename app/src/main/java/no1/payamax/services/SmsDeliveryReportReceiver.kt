package no1.payamax.services

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage
import android.util.Log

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