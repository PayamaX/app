@file:Suppress("unused")

package no1.payamax.services

import android.database.Cursor

/**
 * Column indexes of the standard Android SMS provider ([android.provider.Telephony.Sms]).
 * An index is -1 when the column is not part of the cursor's projection.
 * Vendor-specific columns live in their own classes, e.g. [SamsungCustomPayamakColumns].
 */
class PayamakColumns(cursor: Cursor) {
    val idIndex = cursor.getColumnIndex("_id")
    val threadIdIndex = cursor.getColumnIndex("thread_id")
    val addressIndex = cursor.getColumnIndex("address")
    val personIndex = cursor.getColumnIndex("person")
    val dateIndex = cursor.getColumnIndex("date")
    val sentDateIndex = cursor.getColumnIndex("date_sent")
    val protocolIndex = cursor.getColumnIndex("protocol")
    val readIndex = cursor.getColumnIndex("read")
    val statusIndex = cursor.getColumnIndex("status")
    val typeIndex = cursor.getColumnIndex("type")
    val replyPathPresentIndex = cursor.getColumnIndex("reply_path_present")
    val subjectIndex = cursor.getColumnIndex("subject")
    val bodyIndex = cursor.getColumnIndex("body")
    val serviceCenterIndex = cursor.getColumnIndex("service_center")
    val lockedIndex = cursor.getColumnIndex("locked")
    val errorCodeIndex = cursor.getColumnIndex("error_code")
    val subIdIndex = cursor.getColumnIndex("sub_id")
    val creatorIndex = cursor.getColumnIndex("creator")
    val seenIndex = cursor.getColumnIndex("seen")
}
