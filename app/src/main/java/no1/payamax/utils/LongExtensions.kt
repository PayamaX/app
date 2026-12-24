package no1.payamax.utils

import no1.payamax.R
import no1.payamax.utils.calendar.PersianCalendar
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private val tehranTimezone: TimeZone = TimeZone.getTimeZone("Asia/Tehran")

/** [getStringArray] gives a string array resource in the language of the name. */
fun Long.dayOfWeek(getStringArray: (Int) -> Array<String>): String {
    val calendar = Calendar.getInstance(tehranTimezone, Locale.ENGLISH)
    calendar.timeInMillis = this
    return getStringArray(R.array.weekdays)[calendar.get(Calendar.DAY_OF_WEEK) % 7]
}

/**
 * Date with its weekday first, e.g. "شنبه ۱۵ آذر ۱۴۰۵" or "Saturday 15 Azar 1405". [getStringArray] gives
 * a string array resource in [language].
 */
fun Long.toFormattedDateString(
    calendarType: CalendarType = CalendarType.PERSIAN,
    language: AppLanguage = AppLanguage.PERSIAN,
    getStringArray: (Int) -> Array<String>,
): String {
    val date = when (calendarType.resolvedFor(language)) {
        CalendarType.GREGORIAN -> toGregorianDateString(language, getStringArray)
        else -> toPersianDateString(language, getStringArray)
    }
    return "${dayOfWeek(getStringArray)} $date"
}

/** [getStringArray] gives a string array resource in [language]. */
fun Long.toGregorianDateString(language: AppLanguage = AppLanguage.PERSIAN, getStringArray: (Int) -> Array<String>): String {
    val calendar = Calendar.getInstance(tehranTimezone)
    calendar.timeInMillis = this

    val year = calendar.get(Calendar.YEAR)
    val month = calendar.get(Calendar.MONTH)
    val day = calendar.get(Calendar.DAY_OF_MONTH)

    val monthName = getStringArray(R.array.gregorian_months)[month]
    return "$day $monthName $year".localizedDigits(language)
}

/** [getStringArray] gives a string array resource in [language]. */
fun Long.toPersianDateString(language: AppLanguage = AppLanguage.PERSIAN, getStringArray: (Int) -> Array<String>): String {
    val calendar = Calendar.getInstance(tehranTimezone)
    calendar.timeInMillis = this

    val gYear = calendar.get(Calendar.YEAR)
    val gMonth = calendar.get(Calendar.MONTH)
    val gDay = calendar.get(Calendar.DAY_OF_MONTH)

    val pc = PersianCalendar()
    val (pYear, pMonth, pDay) = pc.gregorianToPersian(gYear, gMonth, gDay)

    val monthName = getStringArray(R.array.persian_months)[pMonth]
    return "$pDay $monthName $pYear".localizedDigits(language)
}

fun Long.toFormattedTimeString(language: AppLanguage = AppLanguage.PERSIAN): String {
    val calendar = Calendar.getInstance(tehranTimezone)
    calendar.timeInMillis = this

    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    val minute = calendar.get(Calendar.MINUTE)

    val timeStr = String.format(Locale.ENGLISH, "%02d:%02d", hour, minute)
    return timeStr.localizedDigits(language)
}

