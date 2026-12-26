package no1.payamax.services

import android.content.ContentValues
import android.content.Context
import android.provider.Telephony
import no1.payamax.utils.DefaultSmsHelper

/**
 * Classifies and announces incoming SMS while another app is the default SMS app. That app stores the
 * message in the Inbox, from where the next sync copies it. If PaX is the default SMS app after all,
 * [PayamaksReceiver] gets the same message and handles it.
 */
class ReceivedPayamaksReceiver : PayamaksReceiver() {
    override fun handles(context: Context, action: String?): Boolean =
        action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION && !DefaultSmsHelper.isDefaultSmsApp(context)

    override fun insertToInbox(context: Context, values: ContentValues): Long? = null
}
