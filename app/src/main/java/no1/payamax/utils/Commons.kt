package no1.payamax.utils

import no1.payamax.contracts.CellNumber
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
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.model.sendStatusOf
import java.time.Instant

object ContactCache {
    private val cache = java.util.Collections.synchronizedMap(mutableMapOf<CellNumber, Contact?>())

    /**
     * Every phone number in the contacts, read in one query the first time a contact
     * is looked up: asking Android once per sender took over a second for a few hundred senders.
     * Null until read, or if the contacts can't be read; then each number is looked up on its own.
     */
    @Volatile
    private var allContacts: PhoneBook? = null
    private var allContactsRead = false

    fun getContact(addressNumber: String, cr: ContentResolver): Contact? {
        val number = phoneNumberOf(addressNumber) ?: return null
        allContacts(cr)?.let { return it.contactWith(number) }
        if (cache.containsKey(number)) {
            return cache[number]
        }
        val result = contact(addressNumber, number, cr)
        cache[number] = result
        return result
    }

    private fun allContacts(cr: ContentResolver): PhoneBook? {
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
 * [text] as a phone number, split into country code and plain number, whatever separators or digits
 * it is written with; null for titles and with fewer than three digits.
 */
fun phoneNumberOf(text: String): CellNumber? {
    val cleaned = SmsAddressUtils.cleanAddress(text)
    if (cleaned.any { it.isLetter() }) return null
    val digits = cleaned.filter { it in '0'..'9' }
    if (digits.length < 3) return null
    return (if (cleaned.startsWith("+")) "+$digits" else digits).cellNumberOrNull()
}

/** Whether both are the same phone number: the plain numbers are equal, and so are the country codes if both have one. */
fun CellNumber.isSameNumberAs(other: CellNumber): Boolean =
    main == other.main && (prefix == other.prefix || prefix == null || other.prefix == null)

/** The contacts by phone number, matched by [isSameNumberAs]. */
class PhoneBook(entries: List<Pair<CellNumber, Contact>>) {
    private val byMain = entries.groupBy { it.first.main }

    /**
     * The contact with [number]. If several match, the one with the same country code, or lack of
     * one, comes first; a number saved under several contacts gives the first.
     */
    fun contactWith(number: CellNumber): Contact? {
        val same = byMain[number.main].orEmpty().filter { it.first.isSameNumberAs(number) }
        return (same.find { it.first.prefix == number.prefix } ?: same.find { it.first.prefix == null } ?: same.firstOrNull())?.second
    }
}

/** Every phone number in the contacts; null if they can't be read. */
private fun readAllContacts(cr: ContentResolver): PhoneBook? = try {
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
        val contacts = mutableListOf<Pair<CellNumber, Contact>>()
        while (cursor.moveToNext()) {
            val number = phoneNumberOf(cursor.getStringOrNull(1) ?: continue) ?: continue
            val name = cursor.getStringOrNull(2) ?: continue
            contacts += number to Contact(cursor.getLong(0), name, cursor.getStringOrNull(3))
        }
        PhoneBook(contacts)
    }
} catch (_: Exception) {
    null
}

/** Asks Android for the contact with [addressNumber], which is [number]. */
private fun contact(addressNumber: String, number: CellNumber, cr: ContentResolver): Contact? {
    return try {
        val contactsUri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(addressNumber)
        )
        cr.query(
            contactsUri,
            arrayOf(
                BaseColumns._ID,
                ContactsContract.PhoneLookup.DISPLAY_NAME,
                ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
                ContactsContract.PhoneLookup.NUMBER
            ),
            null,
            null,
            null
        )?.use {
            val contacts = mutableListOf<Pair<CellNumber, Contact>>()
            while (it.moveToNext()) {
                // Android also returns numbers that only end alike.
                val saved = phoneNumberOf(it.getStringOrNull(3) ?: continue) ?: continue
                contacts += saved to Contact(it.getLong(0), it.getStringOrNull(1) ?: continue, it.getStringOrNull(2))
            }
            PhoneBook(contacts).contactWith(number)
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

/** What [address] means: a number, whatever separators it is written with, or else a title. */
fun originOf(address: String, contact: Contact?): Origin {
    // Sent messages may keep the separators of the contact's number, e.g. "0912 345 6789".
    val number = SmsAddressUtils.cleanAddress(address).cellNumberOrNull()
    return Origin(number, if (number == null) address else null, contact)
}

/** Reads the SMS at the cursor's current position into a [Payamak] attributed to [contact]. */
fun payamakFrom(cursor: Cursor, payamakColumns: PayamakColumns, contact: Contact?): Payamak {
    val address = cursor.getString(payamakColumns.addressIndex) ?: ""
    val smsType = if (payamakColumns.typeIndex >= 0) {
        cursor.getInt(payamakColumns.typeIndex)
    } else {
        Payamak.MESSAGE_TYPE_INBOX
    }
    return Payamak(
        cursor.getLong(payamakColumns.idIndex),
        cursor.getLong(payamakColumns.dateIndex),
        originOf(address, contact),
        cursor.getString(payamakColumns.bodyIndex) ?: "",
        smsType,
        readFlag(cursor, payamakColumns),
        if (payamakColumns.subIdIndex >= 0) cursor.getInt(payamakColumns.subIdIndex) else Payamak.NO_SIM,
        address
    )
}

fun processFast(
    cursor: Cursor,
    payamakColumns: PayamakColumns,
    store: PayamakStoreContract,
    cachedContact: Contact?
): ReviewableProcessedPayamak {
    val payamak = payamakFrom(cursor, payamakColumns, cachedContact)
    val deliveryStatus = payamakColumns.statusIndex.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) }
    val sendStatus = sendStatusOf(payamak.type, deliveryStatus)
    return ReviewableProcessedPayamak(
        ProcessedPayamakModel(payamak.id, payamak, store.usabilityOf(payamak)),
        false,
        sendStatus
    )
}

private fun readFlag(cursor: Cursor, payamakColumns: PayamakColumns): Boolean {
    if (payamakColumns.readIndex < 0) return true
    return cursor.getInt(payamakColumns.readIndex) != 0
}
