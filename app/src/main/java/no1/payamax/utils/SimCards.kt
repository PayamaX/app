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
    // Used from the UI and from background syncs.
    private val cache = HashMap<Int, SimCard>()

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

    /** The SIM with [subId] and what Android tells of it, which is nothing once it is out of the phone; null without an id. */
    fun of(subId: Int): SimCard? =
        if (subId < 0) null else synchronized(cache) { cache.getOrPut(subId) { lookUp(subId) } }

    /** The slot of the SIM with [subId], 0 for SIM 1; null if it is unknown or no longer in the phone. */
    fun slotOf(subId: Int): Int? =
        if (subId < 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) null
        else SubscriptionManager.getSlotIndex(subId).takeIf { it >= 0 }

    /** The SIMs in the phone now. Empty before Android 14, which cannot list them without the phone permission. */
    fun inserted(): List<SimCard> {
        val tm = telephony ?: return emptyList()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return emptyList()
        return try {
            (0 until slotCount(tm)).mapNotNull { slot ->
                SubscriptionManager.getSubscriptionId(slot).takeIf { slotOf(it) != null }?.let { of(it) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not list the SIMs", e)
            emptyList()
        }
    }

    private fun lookUp(subId: Int): SimCard {
        val operator = operatorOf(subId)
        return SimCard(subId, nameOf(subId) ?: operator, numberOf(subId), operator)
    }

    /** The SIM's name from the phone's settings. */
    private fun nameOf(subId: Int): String? =
        try {
            // Needs the phone permission on most phones; without it, the carrier is used.
            context.getSystemService(SubscriptionManager::class.java)
                ?.getActiveSubscriptionInfo(subId)?.displayName?.toString()?.takeIf { it.isNotBlank() }
        } catch (e: SecurityException) {
            null
        }

    /** The SIM's own number, if Android tells it to PaX; usually only with the phone numbers permission. */
    private fun numberOf(subId: Int): String? {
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

    /** The operator that issued the SIM, such as Irancell. */
    private fun operatorOf(subId: Int): String? {
        if (slotOf(subId) == null) return null
        return try {
            telephony?.createForSubscriptionId(subId)?.simOperatorName?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    private fun slotCount(tm: TelephonyManager): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tm.activeModemCount
        else @Suppress("DEPRECATION") tm.phoneCount

    private companion object {
        const val TAG = "SimCards"
    }
}
