package no1.payamax.utils

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

enum class CalendarType {
    /** The usual calendar of the app language. */
    LANGUAGE_DEFAULT,
    PERSIAN,
    GREGORIAN;

    /** The calendar to show dates in: never [LANGUAGE_DEFAULT]. */
    fun resolvedFor(language: AppLanguage): CalendarType = when (this) {
        LANGUAGE_DEFAULT -> when (language) {
            AppLanguage.PERSIAN -> PERSIAN
            AppLanguage.ENGLISH -> GREGORIAN
        }
        else -> this
    }
}

/** The digits phone numbers are shown in. */
enum class PhoneDigits {
    /** Those of the app language. */
    LANGUAGE_DEFAULT,
    PERSIAN,
    ENGLISH;

    /** The digits to show numbers in: never [LANGUAGE_DEFAULT]. */
    fun resolvedFor(language: AppLanguage): PhoneDigits = when (this) {
        LANGUAGE_DEFAULT -> when (language) {
            AppLanguage.PERSIAN -> PERSIAN
            AppLanguage.ENGLISH -> ENGLISH
        }
        else -> this
    }
}

enum class AppLanguage(val code: String) {
    PERSIAN("fa"),
    ENGLISH("en")
}

class UserPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("payamax_user_prefs", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(getSavedThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _calendarType = MutableStateFlow(getSavedCalendarType())
    val calendarType: StateFlow<CalendarType> = _calendarType.asStateFlow()

    private val _phoneDigits = MutableStateFlow(
        prefs.getString(KEY_PHONE_DIGITS, null)
            ?.let { name -> PhoneDigits.entries.firstOrNull { it.name == name } }
            ?: PhoneDigits.LANGUAGE_DEFAULT
    )
    val phoneDigits: StateFlow<PhoneDigits> = _phoneDigits.asStateFlow()

    fun setPhoneDigits(digits: PhoneDigits) {
        prefs.edit().putString(KEY_PHONE_DIGITS, digits.name).apply()
        _phoneDigits.value = digits
    }

    private val _appLanguage = MutableStateFlow(getSavedAppLanguage())
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    private fun getSavedThemeMode(): ThemeMode {
        val name = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        return try {
            ThemeMode.valueOf(name)
        } catch (e: Exception) {
            ThemeMode.SYSTEM
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    private fun getSavedCalendarType(): CalendarType {
        val name = prefs.getString(KEY_CALENDAR_TYPE, null) ?: return CalendarType.LANGUAGE_DEFAULT
        return try {
            CalendarType.valueOf(name)
        } catch (e: Exception) {
            CalendarType.LANGUAGE_DEFAULT
        }
    }

    fun setCalendarType(type: CalendarType) {
        prefs.edit().putString(KEY_CALENDAR_TYPE, type.name).apply()
        _calendarType.value = type
    }

    private fun getSavedAppLanguage(): AppLanguage {
        val name = prefs.getString(KEY_APP_LANGUAGE, AppLanguage.PERSIAN.name) ?: AppLanguage.PERSIAN.name
        return try {
            AppLanguage.valueOf(name)
        } catch (e: Exception) {
            AppLanguage.PERSIAN
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_APP_LANGUAGE, language.name).apply()
        _appLanguage.value = language
    }

    fun shouldShowDefaultSmsPrompt(): Boolean {
        return prefs.getBoolean(KEY_SHOW_DEFAULT_SMS_PROMPT, true)
    }

    fun setDismissDefaultSmsPrompt(neverShowAgain: Boolean = true) {
        prefs.edit().putBoolean(KEY_SHOW_DEFAULT_SMS_PROMPT, !neverShowAgain).apply()
    }

    /** Whether PaX already asked for the phone permissions that tell it each SIM's number. */
    fun wasSimPermissionAsked(): Boolean = prefs.getBoolean(KEY_SIM_PERMISSION_ASKED, false)

    fun setSimPermissionAsked() {
        prefs.edit().putBoolean(KEY_SIM_PERMISSION_ASKED, true).apply()
    }

    fun isFeedbackBannerDismissed(senderKey: String): Boolean {
        if (senderKey.isBlank()) return true
        val dismissed = prefs.getStringSet(KEY_DISMISSED_FEEDBACK_BANNERS, emptySet()) ?: emptySet()
        return dismissed.contains(senderKey)
    }

    fun dismissFeedbackBanner(senderKey: String) {
        if (senderKey.isBlank()) return
        val updated = prefs.getStringSet(KEY_DISMISSED_FEEDBACK_BANNERS, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        if (updated.add(senderKey)) {
            prefs.edit().putStringSet(KEY_DISMISSED_FEEDBACK_BANNERS, updated).apply()
        }
    }

    fun hasCompletedOnboarding(): Boolean {
        return prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
    }

    fun setOnboardingCompleted(completed: Boolean = true) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    companion object {
        private const val KEY_THEME_MODE = "key_theme_mode"
        private const val KEY_CALENDAR_TYPE = "key_calendar_type"
        private const val KEY_APP_LANGUAGE = "key_app_language"
        private const val KEY_PHONE_DIGITS = "key_phone_digits"
        private const val KEY_SHOW_DEFAULT_SMS_PROMPT = "key_show_default_sms_prompt"
        private const val KEY_DISMISSED_FEEDBACK_BANNERS = "key_dismissed_feedback_banners"
        private const val KEY_ONBOARDING_COMPLETED = "key_onboarding_completed"
        private const val KEY_SIM_PERMISSION_ASKED = "key_sim_permission_asked"
    }
}
