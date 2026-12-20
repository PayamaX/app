package no1.payamax.utils

import no1.payamax.contracts.cellNumberOrNull
import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.BaseColumns
import android.provider.ContactsContract
import androidx.core.database.getStringOrNull
import no1.payamax.contracts.Contact
import no1.payamax.contracts.InstantProvider
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.services.PayamakColumns
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.model.SmsSendStatus
import java.time.Instant

object ContactCache {
    private val cache = java.util.Collections.synchronizedMap(mutableMapOf<String, Contact?>())

    fun getContact(addressNumber: String, cr: ContentResolver): Contact? {
        if (addressNumber.isBlank()) return null
        val digits = addressNumber.filter { it.isDigit() }
        val key = if (digits.length >= 7) digits.takeLast(7) else addressNumber
        if (cache.containsKey(key)) {
            return cache[key]
        }
        val result = contact(addressNumber, cr)
        cache[key] = result
        return result
    }

    fun clear() {
        cache.clear()
    }
}

fun contact(addressNumber: String, cr: ContentResolver): Contact? {
    if (addressNumber.isBlank()) return null
    val digits = addressNumber.filter { it.isDigit() }
    if (digits.length < 3) return null

    return try {
        val contactsUri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(addressNumber)
        )
        cr.query(
            contactsUri,
            arrayOf(
                BaseColumns._ID,
                ContactsContract.PhoneLookup.DISPLAY_NAME,
                ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI
            ),
            null,
            null,
            null
        )?.use {
            if (it.moveToFirst()) {
                val photoUri = it.getStringOrNull(2)
                Contact(it.getLong(0), it.getString(1), photoUri)
            } else null
        }
    } catch (_: Exception) {
        null
    }
}

fun dump(it: Cursor): String {
    val output = StringBuffer()
    for (col in it.columnNames.withIndex()) {
        val index = col.index
        val name = col.value
        val type = it.getType(col.index)
        val typeName = typeName(type)
        val value = it.getStringOrNull(col.index)
        output.append("$index\t$name\t$typeName\t$value\n")
    }
    return output.toString()
}

fun typeName(type: Int): String {
    return when (type) {
        Cursor.FIELD_TYPE_BLOB -> "BLOB"
        Cursor.FIELD_TYPE_FLOAT -> "FLOAT"
        Cursor.FIELD_TYPE_INTEGER -> "INT"
        Cursor.FIELD_TYPE_NULL -> "NULL"
        Cursor.FIELD_TYPE_STRING -> "TEXT"
        else -> "ELSE"
    }
}

fun Long.iso8691(): String {
    return Instant.ofEpochMilli(this).toString()
}

fun Long.moment(instantProvider: InstantProvider): String {
    return Instant.ofEpochMilli(this).toString()
}

/** Reads the SMS at the cursor's current position into a [Payamak] attributed to [contact]. */
fun payamakFrom(cursor: Cursor, payamakColumns: PayamakColumns, contact: Contact?): Payamak {
    val addressValue = cursor.getString(payamakColumns.addressIndex) ?: ""
    // Sent messages may keep the separators of the contact's number, e.g. "0912 345 6789".
    val address = SmsAddressUtils.cleanAddress(addressValue).cellNumberOrNull()
    val addressTitle = if (address == null) addressValue else null
    val smsType = if (payamakColumns.typeIndex >= 0) {
        cursor.getInt(payamakColumns.typeIndex)
    } else {
        Payamak.MESSAGE_TYPE_INBOX
    }
    return Payamak(
        cursor.getLong(payamakColumns.idIndex),
        cursor.getLong(payamakColumns.dateIndex),
        Origin(address, addressTitle, contact),
        cursor.getString(payamakColumns.bodyIndex) ?: "",
        smsType,
        readFlag(cursor, payamakColumns),
        if (payamakColumns.subIdIndex >= 0) cursor.getInt(payamakColumns.subIdIndex) else Payamak.NO_SIM
    )
}

fun process(
    cursor: Cursor,
    contentResolver: ContentResolver,
    payamakColumns: PayamakColumns,
    detector: PayamakUsabilityProcessorContract
): ReviewableProcessedPayamak {
    val addressValue = cursor.getString(payamakColumns.addressIndex) ?: ""
    val contactInfo = if (addressValue.isNotBlank()) ContactCache.getContact(addressValue, contentResolver) else null
    val payamak = payamakFrom(cursor, payamakColumns, contactInfo)
    return ReviewableProcessedPayamak(
        ProcessedPayamakModel(payamak.id, payamak, detector.detect(payamak)),
        false
    )
}

fun processFast(
    cursor: Cursor,
    payamakColumns: PayamakColumns,
    detector: PayamakUsabilityProcessorContract,
    cachedContact: Contact?
): ReviewableProcessedPayamak {
    val payamak = payamakFrom(cursor, payamakColumns, cachedContact)
    val sendStatus = when (payamak.type) {
        Payamak.MESSAGE_TYPE_SENT -> SmsSendStatus.SENT
        Payamak.MESSAGE_TYPE_OUTBOX, Payamak.MESSAGE_TYPE_QUEUED -> SmsSendStatus.SENDING
        Payamak.MESSAGE_TYPE_FAILED -> SmsSendStatus.FAILED
        else -> SmsSendStatus.NONE
    }
    return ReviewableProcessedPayamak(
        ProcessedPayamakModel(payamak.id, payamak, detector.detect(payamak)),
        false,
        sendStatus
    )
}

private fun readFlag(cursor: Cursor, payamakColumns: PayamakColumns): Boolean {
    if (payamakColumns.readIndex < 0) return true
    return cursor.getInt(payamakColumns.readIndex) != 0
}
