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
import no1.payamax.model.sendStatusOf
import java.time.Instant

object ContactCache {
    private val cache = java.util.Collections.synchronizedMap(mutableMapOf<String, Contact?>())

    /**
     * Every phone number in the contacts, by [phoneKey], read in one query the first time a contact
     * is looked up: asking Android once per sender took over a second for a few hundred senders.
     * Null until read, or if the contacts can't be read; then each number is looked up on its own.
     */
    @Volatile
    private var allContacts: Map<String, Contact>? = null
    private var allContactsRead = false

    fun getContact(addressNumber: String, cr: ContentResolver): Contact? {
        if (addressNumber.isBlank()) return null
        val all = allContacts(cr)
        if (all != null) {
            val key = phoneKey(addressNumber) ?: return null
            return all[key]
        }
        val digits = addressNumber.filter { it.isDigit() }
        val key = if (digits.length >= 7) digits.takeLast(7) else addressNumber
        if (cache.containsKey(key)) {
            return cache[key]
        }
        val result = contact(addressNumber, cr)
        cache[key] = result
        return result
    }

    private fun allContacts(cr: ContentResolver): Map<String, Contact>? {
        if (allContactsRead) return allContacts
        synchronized(this) {
            if (!allContactsRead) {
                allContacts = readAllContacts(cr)
                allContactsRead = true
            }
        }
        return allContacts
    }

    fun clear() {
        synchronized(this) {
            cache.clear()
            allContacts = null
            allContactsRead = false
        }
    }
}

/**
 * The key a phone number is matched by: its last 10 digits ("09123456789", "+989123456789" and
 * "9123456789" all give "9123456789"), or all of them if shorter; null without at least 3 digits.
 */
fun phoneKey(number: String): String? {
    val digits = number.filter { it.isDigit() }.map { Character.getNumericValue(it).toString() }.joinToString("")
    if (digits.length < 3) return null
    return if (digits.length > 10) digits.takeLast(10) else digits
}

/** Every phone number in the contacts by [phoneKey]; null if they can't be read. */
private fun readAllContacts(cr: ContentResolver): Map<String, Contact>? = try {
    cr.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
        ),
        null,
        null,
        null
    )?.use { cursor ->
        val contacts = HashMap<String, Contact>()
        while (cursor.moveToNext()) {
            val key = phoneKey(cursor.getStringOrNull(1) ?: continue) ?: continue
            val name = cursor.getStringOrNull(2) ?: continue
            // A number saved under several contacts keeps the first.
            contacts.putIfAbsent(key, Contact(cursor.getLong(0), name, cursor.getStringOrNull(3)))
        }
        contacts
    }
} catch (_: Exception) {
    null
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

fun processFast(
    cursor: Cursor,
    payamakColumns: PayamakColumns,
    detector: PayamakUsabilityProcessorContract,
    cachedContact: Contact?
): ReviewableProcessedPayamak {
    val payamak = payamakFrom(cursor, payamakColumns, cachedContact)
    val deliveryStatus = payamakColumns.statusIndex.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) }
    val sendStatus = sendStatusOf(payamak.type, deliveryStatus)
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
