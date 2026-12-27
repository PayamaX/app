package no1.payamax.modules.payamak

import no1.payamax.utils.SimCard
import android.database.Cursor
import no1.payamax.contracts.Contact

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

