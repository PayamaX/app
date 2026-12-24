package no1.payamax.modules.payamak

import no1.payamax.utils.SimCards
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

    /** How many messages [queryAll] would return; null if they can't be read. */
    fun countAll(): Int? = queryAll()?.use { it.count }

    fun contactFor(address: String): Contact?

    /** The SIM with [subId] as it is now; null if [subId] is not a SIM. */
    fun simFor(subId: Int): StoredSim? = null

    /** Forgets what [simFor] has learned, so the SIMs are looked up again. */
    fun refreshSims() {}
}

class AndroidSmsSource(private val context: Context) : SmsSource {
    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    override fun queryAll(): Cursor? = context.contentResolver.query(
        "content://sms".toUri(),
        arrayOf("_id", "date", "address", "body", "type", "read", "sub_id"),
        null,
        null,
        "date desc"
    )

    override fun countAll(): Int? = context.contentResolver.query(
        "content://sms".toUri(), arrayOf("_id"), null, null, null
    )?.use { it.count }

    override fun contactFor(address: String): Contact? =
        if (address.isBlank()) null else ContactCache.getContact(address, context.contentResolver)

    @Volatile
    private var simCards = SimCards(context)

    override fun refreshSims() {
        simCards = SimCards(context)
    }

    override fun simFor(subId: Int): StoredSim? =
        if (subId < 0) null else StoredSim(subId, simCards.nameOf(subId), simCards.numberOf(subId), simCards.operatorOf(subId))
}

/** The rules a verdict depends on; see [no1.payamax.services.RankedOriginProcessor]. */
interface VerdictRules {
    /** Changes whenever verdicts computed before must be recomputed; null while not loaded. */
    val rulesFingerprint: String?

    suspend fun ensureLoaded()
}
