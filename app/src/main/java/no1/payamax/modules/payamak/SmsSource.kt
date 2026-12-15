package no1.payamax.modules.payamak

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import no1.payamax.contracts.Contact
import no1.payamax.utils.ContactCache

/** Read access to the device's SMS provider and contacts, as needed by [PayamakStoreService]. */
interface SmsSource {
    fun hasPermission(): Boolean

    /** All messages, newest first, with at least _id, date, address, body, type and read. */
    fun queryAll(): Cursor?

    fun contactFor(address: String): Contact?
}

class AndroidSmsSource(private val context: Context) : SmsSource {
    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    override fun queryAll(): Cursor? = context.contentResolver.query(
        "content://sms".toUri(),
        arrayOf("_id", "date", "address", "body", "type", "read"),
        null,
        null,
        "date desc"
    )

    override fun contactFor(address: String): Contact? =
        if (address.isBlank()) null else ContactCache.getContact(address, context.contentResolver)
}

/** The rules a verdict depends on; see [no1.payamax.services.RankedOriginProcessor]. */
interface VerdictRules {
    /** Changes whenever verdicts computed before must be recomputed; null while not loaded. */
    val rulesFingerprint: String?

    suspend fun ensureLoaded()
}
