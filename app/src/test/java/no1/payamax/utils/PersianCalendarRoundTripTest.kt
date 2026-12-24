package no1.payamax.utils

import no1.payamax.utils.calendar.PersianCalendar
import org.junit.Assert.assertEquals
import org.junit.Test

/** Solar Hijri dates, including the turn of the year. Months are zero-based both ways (0 is Farvardin, January). */
class PersianCalendarRoundTripTest {
    @Test
    fun `when a date is around Nowruz, then it converts to the right Persian year and back`() {
        // Arrange
        val calendar = PersianCalendar()

        // Act
        val nowruz = calendar.gregorianToPersian(2026, 2, 21)
        val nowruzBack = calendar.persianToGregorian(1405, 0, 1)
        val dayBefore = calendar.gregorianToPersian(2026, 2, 20)
        val december = calendar.gregorianToPersian(2026, 11, 20)

        // Assert
        assertEquals(Triple(1405, 0, 1), nowruz)
        assertEquals(Triple(2026, 2, 21), nowruzBack)
        assertEquals(Triple(1404, 11, 29), dayBefore)
        assertEquals(Triple(1405, 8, 29), december)
    }

    @Test
    fun `when any day of two years is converted, then it converts back to itself`() {
        // Arrange
        val calendar = PersianCalendar()
        val start = java.time.LocalDate.of(2025, 1, 1)
        val days = (0L until 730L).map { start.plusDays(it) }.map { Triple(it.year, it.monthValue - 1, it.dayOfMonth) }

        // Act
        val converted = days.map { (year, month, day) ->
            val (y, m, d) = calendar.gregorianToPersian(year, month, day)
            calendar.persianToGregorian(y, m, d)
        }

        // Assert
        assertEquals(days, converted)
    }
}
