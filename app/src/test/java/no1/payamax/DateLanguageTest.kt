package no1.payamax

import no1.payamax.utils.AppLanguage
import no1.payamax.utils.CalendarType
import no1.payamax.utils.dayOfWeek
import no1.payamax.utils.localizedDigits
import no1.payamax.utils.toFormattedDateString
import no1.payamax.utils.toFormattedTimeString
import no1.payamax.utils.toGregorianDateString
import no1.payamax.utils.toPersianDateString
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DateLanguageTest {

    // Sunday 20 December 2026, 13:07 in Tehran
    private val time = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply {
        set(2026, Calendar.DECEMBER, 20, 13, 7, 0)
    }.timeInMillis

    private fun date(calendarType: CalendarType, language: AppLanguage) =
        time.toFormattedDateString(calendarType, language, TestStringArrays.of(language))

    @Test
    fun `when the app is in English, then dates are in English`() {
        // Arrange
        val language = AppLanguage.ENGLISH

        // Act
        val persian = date(CalendarType.PERSIAN, language)
        val gregorian = date(CalendarType.GREGORIAN, language)

        // Assert
        assertEquals("Sunday 29 Azar 1405", persian)
        assertEquals("Sunday 20 December 2026", gregorian)
    }

    @Test
    fun `when the app is in Persian, then dates are in Persian`() {
        // Arrange
        val language = AppLanguage.PERSIAN

        // Act
        val persian = date(CalendarType.PERSIAN, language)
        val gregorian = date(CalendarType.GREGORIAN, language)

        // Assert
        assertEquals("یک‌شنبه ۲۹ آذر ۱۴۰۵", persian)
        assertEquals("یک‌شنبه ۲۰ دسامبر ۲۰۲۶", gregorian)
    }

    @Test
    fun `when the calendar is the language default, then dates use the calendar of the language`() {
        // Arrange
        val calendar = CalendarType.LANGUAGE_DEFAULT

        // Act
        val english = date(calendar, AppLanguage.ENGLISH)
        val persian = date(calendar, AppLanguage.PERSIAN)

        // Assert
        assertEquals("Sunday 20 December 2026", english)
        assertEquals("یک‌شنبه ۲۹ آذر ۱۴۰۵", persian)
    }

    @Test
    fun `when a time or number is shown, then its digits follow the language`() {
        // Arrange
        val text = "3 messages"

        // Act
        val englishTime = time.toFormattedTimeString(AppLanguage.ENGLISH)
        val persianTime = time.toFormattedTimeString(AppLanguage.PERSIAN)
        val englishText = text.localizedDigits(AppLanguage.ENGLISH)

        // Assert
        assertEquals("13:07", englishTime)
        assertEquals("۱۳:۰۷", persianTime)
        assertEquals("3 messages", englishText)
    }

    @Test
    fun `when a Gregorian date is shown, then its month name comes from the string arrays of the language`() {
        // Arrange
        val months = (Calendar.JANUARY..Calendar.DECEMBER).map { month ->
            Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply { set(2026, month, 15, 12, 0, 0) }.timeInMillis
        }

        // Act
        val names = AppLanguage.entries.associateWith { language ->
            months.map { it.toGregorianDateString(language, TestStringArrays.of(language)).split(" ")[1] }
        }

        // Assert
        assertEquals(
            listOf("ژانویه", "فوریه", "مارس", "آوریل", "می", "ژوئن", "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر"),
            names[AppLanguage.PERSIAN]
        )
        assertEquals(
            listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"),
            names[AppLanguage.ENGLISH]
        )
    }

    @Test
    fun `when a Persian date is shown, then its month name comes from the string arrays of the language`() {
        // Arrange
        // The 10th of each Gregorian month from April falls in Farvardin, Ordibehesht and so on.
        val months = (0..11).map { month ->
            Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply { set(2026, Calendar.APRIL + month, 10, 12, 0, 0) }.timeInMillis
        }

        // Act
        val names = AppLanguage.entries.associateWith { language ->
            months.map { it.toPersianDateString(language, TestStringArrays.of(language)).split(" ")[1] }
        }

        // Assert
        assertEquals(
            listOf("فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور", "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"),
            names[AppLanguage.PERSIAN]
        )
        assertEquals(
            listOf("Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar", "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"),
            names[AppLanguage.ENGLISH]
        )
    }

    @Test
    fun `when a weekday is shown, then its name comes from the string arrays of the language`() {
        // Arrange
        // 19 December 2026 is a Saturday.
        val week = (19..25).map { day ->
            Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply { set(2026, Calendar.DECEMBER, day, 12, 0, 0) }.timeInMillis
        }

        // Act
        val names = AppLanguage.entries.associateWith { language -> week.map { it.dayOfWeek(TestStringArrays.of(language)) } }

        // Assert
        assertEquals(listOf("شنبه", "یک‌شنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنج‌شنبه", "جمعه"), names[AppLanguage.PERSIAN])
        assertEquals(listOf("Saturday", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday"), names[AppLanguage.ENGLISH])
    }
}
