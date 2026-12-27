package no1.payamax.modules.payamak

import no1.payamax.access.RequiredPermissions
import no1.payamax.utils.SimCard
import no1.payamax.utils.SimCards
import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.Telephony
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import no1.payamax.contracts.Contact
import no1.payamax.utils.ContactCache

/**
 * The device's SMS provider and contacts, as needed by [PayamakStoreService], which copies the messages
 * into PaX's own database. Nothing else reads messages from the provider.
 */
interface PayamakSource {
    fun hasPermission(): Boolean

    /** All messages, newest first, with at least _id, date, address, body, type and read. */
    fun queryAll(): Cursor?

    /** How many messages [queryAll] would return; null if they can't be read. */
    fun countAll(): Int? = queryAll()?.use { it.count }

    fun contactFor(address: String): Contact?

    /** The SIM with [subId] as it is now; null if [subId] is not a SIM. */
    fun simFor(subId: Int): SimCard? = null

    /** Forgets what [simFor] has learned, so the SIMs are looked up again. */
    fun refreshSims() {}

    // Android's copy must follow the changes made in PaX. Only the default SMS app may write to it.

    /** Whether the changes below reach Android's copy; if not, what was read in PaX is only known here. */
    fun canChange(): Boolean = true

    fun markRead(ids: Collection<Long>) {}

    /** Stores the delivery [status] (Telephony.Sms.STATUS_*) of message [id]. */
    fun setStatus(id: Long, status: Int) {}

    /** Returns how many messages were deleted, 0 if it failed. */
    fun delete(ids: Collection<Long>): Int = 0
}

class AndroidPayamakSource(
    private val context: Context,
    private val requiredPermissions: RequiredPermissions,
) : PayamakSource {
    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    override fun canChange(): Boolean = requiredPermissions.canChangePayamaks

    override fun queryAll(): Cursor? = context.contentResolver.query(
        "content://sms".toUri(),
        arrayOf("_id", "date", "address", "body", "type", "read", "sub_id", "status"),
        null,
        null,
        "date desc"
    )

    override fun countAll(): Int? = context.contentResolver.query(
        "content://sms".toUri(), arrayOf("_id"), null, null, null
    )?.use { it.count }

    override fun contactFor(address: String): Contact? =
        if (address.isBlank()) null else ContactCache.getContact(address, context.contentResolver)

    override fun markRead(ids: Collection<Long>) {
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
        changeEach(ids) { where, args -> context.contentResolver.update("content://sms".toUri(), values, where, args) }
    }

    override fun setStatus(id: Long, status: Int) {
        val values = ContentValues().apply { put(Telephony.Sms.STATUS, status) }
        changeEach(listOf(id)) { where, args -> context.contentResolver.update("content://sms".toUri(), values, where, args) }
    }

    override fun delete(ids: Collection<Long>): Int =
        changeEach(ids) { where, args -> context.contentResolver.delete("content://sms".toUri(), where, args) }

    /** Runs [change] with selections of [ids], a few at a time; returns how many messages it changed. */
    private fun changeEach(ids: Collection<Long>, change: (String, Array<String>) -> Int): Int {
        var changed = 0
        try {
            for (chunk in ids.chunked(200)) {
                changed += change("_id IN (${chunk.joinToString(",") { "?" }})", chunk.map { it.toString() }.toTypedArray())
            }
        } catch (e: Exception) {
            Log.w("PayamakSource", "Could not change the SMS provider", e)
        }
        return changed
    }

    @Volatile
    private var simCards = SimCards(context)

    override fun refreshSims() {
        simCards = SimCards(context)
    }

    override fun simFor(subId: Int): SimCard? = simCards.of(subId)
}
