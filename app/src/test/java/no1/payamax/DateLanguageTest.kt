package no1.payamax

import no1.payamax.utils.AppLanguage
import no1.payamax.utils.CalendarType
import no1.payamax.utils.localizedDigits
import no1.payamax.utils.toFormattedDateString
import no1.payamax.utils.toFormattedTimeString
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DateLanguageTest {

    // Sunday 20 December 2026, 13:07 in Tehran
    private val time = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply {
        set(2026, Calendar.DECEMBER, 20, 13, 7, 0)
    }.timeInMillis

    @Test
    fun `dates are in English when the app is in English`() {
        assertEquals("Sunday 29 Azar 1405", time.toFormattedDateString(CalendarType.PERSIAN, AppLanguage.ENGLISH))
        assertEquals("Sunday 20 December 2026", time.toFormattedDateString(CalendarType.GREGORIAN, AppLanguage.ENGLISH))
    }

    @Test
    fun `dates are in Persian when the app is in Persian`() {
        assertEquals("یک‌شنبه ۲۹ آذر ۱۴۰۵", time.toFormattedDateString(CalendarType.PERSIAN, AppLanguage.PERSIAN))
        assertEquals("یک‌شنبه ۲۰ دسامبر ۲۰۲۶", time.toFormattedDateString(CalendarType.GREGORIAN, AppLanguage.PERSIAN))
    }

    @Test
    fun `language default uses the calendar of the language`() {
        assertEquals("Sunday 20 December 2026", time.toFormattedDateString(CalendarType.LANGUAGE_DEFAULT, AppLanguage.ENGLISH))
        assertEquals("یک‌شنبه ۲۹ آذر ۱۴۰۵", time.toFormattedDateString(CalendarType.LANGUAGE_DEFAULT, AppLanguage.PERSIAN))
    }

    @Test
    fun `times and digits follow the language`() {
        assertEquals("13:07", time.toFormattedTimeString(AppLanguage.ENGLISH))
        assertEquals("۱۳:۰۷", time.toFormattedTimeString(AppLanguage.PERSIAN))
        assertEquals("3 messages", "3 messages".localizedDigits(AppLanguage.ENGLISH))
    }
}
