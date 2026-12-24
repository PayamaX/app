package no1.payamax

import no1.payamax.utils.AppLanguage
import no1.payamax.utils.calendar.PersianCalendar
import no1.payamax.utils.toGregorianDateString
import no1.payamax.utils.toPersianDateString
import no1.payamax.utils.toPersianDigits
import no1.payamax.utils.toFormattedTimeString
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PersianCalendarTest {

    @Test
    fun `when a Gregorian date is converted, then the Persian date has a zero-based month`() {
        // Arrange
        val pc = PersianCalendar()

        // Act
        val (year, month, day) = pc.gregorianToPersian(2026, 9, 28) // Month 9 is October (0-based)

        // Assert
        // 2026-10-28 -> 1405-08-06 (6 Aban 1405)
        assertEquals(1405, year)
        assertEquals(7, month) // 0-based month index for Aban (7)
        assertEquals(6, day)
    }

    @Test
    fun `when text has English digits, then they become Persian and Persian ones stay`() {
        // Arrange
        val texts = listOf("1234567890", "۱۲34۵۶۷۸۹0", "۱۲۳۴۵۶۷۸۹۰")

        // Act
        val persian = texts.map { it.toPersianDigits() }

        // Assert
        assertEquals(List(3) { "۱۲۳۴۵۶۷۸۹۰" }, persian)
    }

    @Test
    fun `when a time is shown in the Persian calendar, then it has the Persian day, month name and year`() {
        // Arrange
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran"))
        cal.set(2026, Calendar.OCTOBER, 28, 14, 30)
        val millis = cal.timeInMillis

        // Act
        val dateStr = millis.toPersianDateString(getStringArray = TestStringArrays.of(AppLanguage.PERSIAN))

        // Assert
        // 28 October 2026 corresponds to 6 Aban 1405
        assertEquals("۶ آبان ۱۴۰۵", dateStr)
    }

    @Test
    fun `when a time is shown, then it has the hour and minute in Tehran`() {
        // Arrange
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran"))
        cal.set(2026, Calendar.OCTOBER, 28, 14, 30)
        val millis = cal.timeInMillis

        // Act
        val timeStr = millis.toFormattedTimeString()

        // Assert
        assertEquals("۱۴:۳۰", timeStr)
    }

    @Test
    fun `when a time is shown in the Gregorian calendar, then it has the Gregorian day, month name and year`() {
        // Arrange
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran"))
        cal.set(2026, Calendar.OCTOBER, 31, 14, 30)
        val millis = cal.timeInMillis

        // Act
        val dateStr = millis.toGregorianDateString(getStringArray = TestStringArrays.of(AppLanguage.PERSIAN))

        // Assert
        assertEquals("۳۱ اکتبر ۲۰۲۶", dateStr)
    }
}
