package no1.payamax.services

import android.content.ContentValues
import android.content.Context
import android.provider.Telephony

/**
 * Classifies and announces incoming SMS in the expert build, which is never the default SMS app. The app
 * that is stores the message in the Inbox, from where the next sync copies it.
 */
class ReceivedPayamaksReceiver : PayamaksReceiver() {
    override fun handles(action: String?): Boolean = action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION

    override fun insertToInbox(context: Context, values: ContentValues): Long? = null
}
