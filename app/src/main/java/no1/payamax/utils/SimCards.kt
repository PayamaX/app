package no1.payamax.utils

import android.content.Context
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log

/**
 * Looks up the phone's SIMs by subscription id, the `sub_id` stored with each message, using only
 * what Android tells apps without the phone permission. Results are kept, so create one per screen.
 */
class SimCards(private val context: Context) {
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val cache = HashMap<Int, SimCard?>()
    // Plain maps, as "unknown" (null) is kept too; used from the UI and from background syncs.
    private val names = HashMap<Int, String?>()
    private val numbers = HashMap<Int, String?>()

    /** Whether more than one SIM is in use, the only case where choosing one matters. */
    val hasSeveralSims: Boolean by lazy {
        val tm = telephony ?: return@lazy false
        try {
            (0 until slotCount(tm)).count { tm.getSimState(it) == TelephonyManager.SIM_STATE_READY } > 1
        } catch (e: Exception) {
            Log.w(TAG, "Could not count the SIMs", e)
            false
        }
    }

    /** The SIM with [subId], or null if it is unknown or no longer in the phone. */
    fun of(subId: Int): SimCard? = synchronized(cache) { cache.getOrPut(subId) { lookUp(subId) } }

    /** The SIMs in the phone now, by subscription id. Empty before Android 14, which cannot list them without the phone permission. */
    fun inserted(): List<Pair<Int, SimCard>> {
        val tm = telephony ?: return emptyList()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return emptyList()
        return try {
            (0 until slotCount(tm)).mapNotNull { slot ->
                val subId = SubscriptionManager.getSubscriptionId(slot)
                of(subId)?.let { subId to it }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not list the SIMs", e)
            emptyList()
        }
    }

    /** The SIM's name from the phone's settings, else its carrier; null if unknown. */
    fun nameOf(subId: Int): String? = synchronized(names) { names.getOrPut(subId) { lookUpName(subId) } }

    private fun lookUpName(subId: Int): String? {
        if (subId < 0) return null
        val given = try {
            // Needs the phone permission on most phones; without it, the carrier is used.
            context.getSystemService(SubscriptionManager::class.java)
                ?.getActiveSubscriptionInfo(subId)?.displayName?.toString()?.takeIf { it.isNotBlank() }
        } catch (e: SecurityException) {
            null
        }
        return given ?: of(subId)?.carrier
    }

    /** The operator that issued the SIM, such as Irancell; null if unknown or the SIM is no longer in the phone. */
    fun operatorOf(subId: Int): String? = of(subId)?.carrier

    /** The SIM's own number, if Android tells it to PaX; usually only with the phone numbers permission. */
    fun numberOf(subId: Int): String? = synchronized(numbers) { numbers.getOrPut(subId) { lookUpNumber(subId) } }

    private fun lookUpNumber(subId: Int): String? {
        if (subId < 0) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.getSystemService(SubscriptionManager::class.java)?.getPhoneNumber(subId)
            } else {
                @Suppress("DEPRECATION")
                telephony?.createForSubscriptionId(subId)?.line1Number
            }?.takeIf { it.isNotBlank() }
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the number of SIM $subId", e)
            null
        }
    }

    private fun lookUp(subId: Int): SimCard? {
        if (subId < 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val slot = SubscriptionManager.getSlotIndex(subId)
        if (slot < 0) return null
        val carrier = try {
            telephony?.createForSubscriptionId(subId)?.simOperatorName?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
        return SimCard(slot, carrier)
    }

    private fun slotCount(tm: TelephonyManager): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tm.activeModemCount
        else @Suppress("DEPRECATION") tm.phoneCount

    private companion object {
        const val TAG = "SimCards"
    }
}
