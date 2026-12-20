package no1.payamax.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import no1.payamax.utils.AppLanguage
import no1.payamax.utils.CalendarType
import no1.payamax.utils.PhoneDigits
import no1.payamax.utils.ThemeMode
import no1.payamax.utils.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The user's settings: what they default to, that they are kept, and what "language default" means. */
class UserPreferencesTest {
    private val store = FakePreferences()
    private val context = object : ContextWrapper(null) {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = store
    }

    private fun prefs() = UserPreferences(context)

    @Test
    fun `defaults`() {
        val p = prefs()
        assertEquals(ThemeMode.SYSTEM, p.themeMode.value)
        assertEquals(AppLanguage.PERSIAN, p.appLanguage.value)
        assertEquals(PhoneDigits.LANGUAGE_DEFAULT, p.phoneDigits.value)
        assertFalse(p.hasCompletedOnboarding())
        assertTrue(p.shouldShowDefaultSmsPrompt())
        assertFalse(p.wasSimPermissionAsked())
    }

    @Test
    fun `settings are kept for the next launch`() {
        prefs().apply {
            setThemeMode(ThemeMode.DARK)
            setCalendarType(CalendarType.GREGORIAN)
            setAppLanguage(AppLanguage.ENGLISH)
            setPhoneDigits(PhoneDigits.PERSIAN)
            setOnboardingCompleted()
            setDismissDefaultSmsPrompt()
            setSimPermissionAsked()
            dismissFeedbackBanner("BANK")
        }
        val p = prefs()
        assertEquals(ThemeMode.DARK, p.themeMode.value)
        assertEquals(CalendarType.GREGORIAN, p.calendarType.value)
        assertEquals(AppLanguage.ENGLISH, p.appLanguage.value)
        assertEquals(PhoneDigits.PERSIAN, p.phoneDigits.value)
        assertTrue(p.hasCompletedOnboarding())
        assertFalse(p.shouldShowDefaultSmsPrompt())
        assertTrue(p.wasSimPermissionAsked())
        assertTrue(p.isFeedbackBannerDismissed("BANK"))
        assertFalse(p.isFeedbackBannerDismissed("SHOP"))
    }

    @Test
    fun `changes are published right away`() {
        val p = prefs()
        p.setPhoneDigits(PhoneDigits.ENGLISH)
        assertEquals(PhoneDigits.ENGLISH, p.phoneDigits.value)
    }

    @Test
    fun `an unknown stored value falls back to the default`() {
        store.edit().putString("key_phone_digits", "KLINGON").apply()
        assertEquals(PhoneDigits.LANGUAGE_DEFAULT, prefs().phoneDigits.value)
    }

    @Test
    fun `language default follows the app language`() {
        assertEquals(CalendarType.PERSIAN, CalendarType.LANGUAGE_DEFAULT.resolvedFor(AppLanguage.PERSIAN))
        assertEquals(CalendarType.GREGORIAN, CalendarType.LANGUAGE_DEFAULT.resolvedFor(AppLanguage.ENGLISH))
        assertEquals(CalendarType.PERSIAN, CalendarType.PERSIAN.resolvedFor(AppLanguage.ENGLISH))
        assertEquals(PhoneDigits.PERSIAN, PhoneDigits.LANGUAGE_DEFAULT.resolvedFor(AppLanguage.PERSIAN))
        assertEquals(PhoneDigits.ENGLISH, PhoneDigits.LANGUAGE_DEFAULT.resolvedFor(AppLanguage.ENGLISH))
        assertEquals(PhoneDigits.ENGLISH, PhoneDigits.ENGLISH.resolvedFor(AppLanguage.PERSIAN))
        assertEquals("fa", AppLanguage.PERSIAN.code)
        assertEquals("en", AppLanguage.ENGLISH.code)
    }
}

/** In-memory [SharedPreferences]. */
class FakePreferences : SharedPreferences {
    private val values = HashMap<String, Any?>()

    override fun getAll(): MutableMap<String, *> = HashMap(values)
    override fun getString(key: String?, defValue: String?) = values[key] as String? ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?) = values[key] as MutableSet<String>? ?: defValues
    override fun getInt(key: String?, defValue: Int) = values[key] as Int? ?: defValue
    override fun getLong(key: String?, defValue: Long) = values[key] as Long? ?: defValue
    override fun getFloat(key: String?, defValue: Float) = values[key] as Float? ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean) = values[key] as Boolean? ?: defValue
    override fun contains(key: String?) = values.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = HashMap<String, Any?>()
        private var clear = false
        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { changes[key] = values?.toMutableSet() }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            apply(); return true
        }
        override fun apply() {
            if (clear) values.clear()
            for ((k, v) in changes) if (v == null) values.remove(k) else values[k] = v
        }
    }
}
