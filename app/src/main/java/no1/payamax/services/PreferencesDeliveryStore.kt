package no1.payamax.services

import android.content.Context
import android.content.SharedPreferences

/** A [DeliveryStore] in the app's shared preferences. */
class PreferencesDeliveryStore(private val preferences: SharedPreferences) : DeliveryStore {
    override fun get(key: String): String? = preferences.getString(key, null)
    override fun put(key: String, value: String) = preferences.edit().putString(key, value).apply()
    override fun remove(key: String) = preferences.edit().remove(key).apply()
    override fun keys(): Set<String> = preferences.all.keys

    companion object {
        fun of(context: Context): DeliveryTracker = DeliveryTracker(
            PreferencesDeliveryStore(context.getSharedPreferences("sms_delivery", Context.MODE_PRIVATE))
        )
    }
}