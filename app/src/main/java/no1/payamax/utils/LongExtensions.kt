package no1.payamax.utils

import no1.payamax.utils.calendar.PersianCalendar
import no1.payamax.utils.calendar.PersianCalendarConstants
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private val persianTimeZone: TimeZone = TimeZone.getTimeZone("Asia/Tehran")

fun Long.dayOfWeek(language: AppLanguage = AppLanguage.PERSIAN): String {
    val calendar = Calendar.getInstance(persianTimeZone, Locale.ENGLISH)
    calendar.timeInMillis = this
    val names = when (language) {
        AppLanguage.PERSIAN -> PersianCalendarConstants.persianWeekDays
        AppLanguage.ENGLISH -> PersianCalendarConstants.weekDaysInEnglish
    }
    return names[calendar.get(Calendar.DAY_OF_WEEK) % 7]
}

/** Date with its weekday first, e.g. "شنبه ۱۵ آذر ۱۴۰۵" or "Saturday 15 Azar 1405". */
fun Long.toFormattedDateString(
    calendarType: CalendarType = CalendarType.PERSIAN,
    language: AppLanguage = AppLanguage.PERSIAN,
): String {
    val date = when (calendarType.resolvedFor(language)) {
        CalendarType.GREGORIAN -> toGregorianDateString(language)
        else -> toPersianDateString(language)
    }
    return "${dayOfWeek(language)} $date"
}

fun Long.toGregorianDateString(language: AppLanguage = AppLanguage.PERSIAN): String {
    val calendar = Calendar.getInstance(persianTimeZone)
    calendar.timeInMillis = this

    val year = calendar.get(Calendar.YEAR)
    val month = calendar.get(Calendar.MONTH)
    val day = calendar.get(Calendar.DAY_OF_MONTH)

    val monthNames = when (language) {
        AppLanguage.PERSIAN -> arrayOf(
            "ژانویه", "فوریه", "مارس", "آوریل", "می", "ژوئن",
            "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر"
        )
        AppLanguage.ENGLISH -> arrayOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
    }
    val monthName = monthNames.getOrElse(month) { "" }
    return "$day $monthName $year".localizedDigits(language)
}

fun Long.toPersianDateString(language: AppLanguage = AppLanguage.PERSIAN): String {
    val calendar = Calendar.getInstance(persianTimeZone)
    calendar.timeInMillis = this

    val gYear = calendar.get(Calendar.YEAR)
    val gMonth = calendar.get(Calendar.MONTH)
    val gDay = calendar.get(Calendar.DAY_OF_MONTH)

    val pc = PersianCalendar()
    val (pYear, pMonth, pDay) = pc.gregorianToPersian(gYear, gMonth, gDay)

    val monthNames = when (language) {
        AppLanguage.PERSIAN -> PersianCalendarConstants.persianMonthNames
        AppLanguage.ENGLISH -> PersianCalendarConstants.persianMonthNamesInEnglish
    }
    val monthName = monthNames[pMonth]
    return "$pDay $monthName $pYear".localizedDigits(language)
}

fun Long.toFormattedTimeString(language: AppLanguage = AppLanguage.PERSIAN): String {
    val calendar = Calendar.getInstance(persianTimeZone)
    calendar.timeInMillis = this

    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    val minute = calendar.get(Calendar.MINUTE)

    val timeStr = String.format(Locale.ENGLISH, "%02d:%02d", hour, minute)
    return timeStr.localizedDigits(language)
}

/** Persian digits when the app is in Persian, unchanged otherwise. */
fun String.localizedDigits(language: AppLanguage): String = when (language) {
    AppLanguage.PERSIAN -> toPersianDigits()
    AppLanguage.ENGLISH -> this
}

/** Persian (۰–۹) and Arabic (٠–٩) digits turned into English ones, as phone numbers are stored. */
fun String.toEnglishDigits(): String = buildString(length) {
    for (c in this@toEnglishDigits) {
        append(
            when (c) {
                in '۰'..'۹' -> '0' + (c - '۰')
                in '٠'..'٩' -> '0' + (c - '٠')
                else -> c
            }
        )
    }
}

/** The Arabic ي and ك turned into the Persian ی and ک, so both spellings match in searches. */
fun String.toPersianLetters(): String = replace('ي', 'ی').replace('ك', 'ک')

/**
 * Text as it is stored and searched in `PayamakEntity.queryable`: Persian letters for ي and ك,
 * and spaces for zero-width non-joiners. Migration 4 does the same in SQL.
 */
fun String.toQueryable(): String = toPersianLetters().replace('\u200C', ' ')

/**
 * [this] wrapped in a Unicode isolate whose direction follows its first letter: right to left for
 * Persian, Arabic or Hebrew, left to right otherwise. So "yeah!" stays "yeah!" in a Persian layout.
 */
fun String.isolatedByFirstLetter(): String {
    val first = firstOrNull { it.isLetter() }
    val rtl = first != null && Character.getDirectionality(first).let {
        it == Character.DIRECTIONALITY_RIGHT_TO_LEFT || it == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
    }
    return (if (rtl) "\u2067" else "\u2066") + this + "\u2069"
}

fun String.toPersianDigits(): String {
    val englishDigits = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9')
    val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    var result = this
    for (i in 0..9) {
        result = result.replace(englishDigits[i], persianDigits[i])
    }
    return result
}
