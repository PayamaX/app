package no1.payamax.utils

import no1.payamax.utils.calendar.PersianCalendar
import org.junit.Assert.assertEquals
import org.junit.Test

/** Solar Hijri dates, including the turn of the year. Months are zero-based both ways (0 is Farvardin, January). */
class PersianCalendarRoundTripTest {
    @Test
    fun `Nowruz and back`() {
        val calendar = PersianCalendar()
        assertEquals(Triple(1405, 0, 1), calendar.gregorianToPersian(2026, 2, 21))
        assertEquals(Triple(2026, 2, 21), calendar.persianToGregorian(1405, 0, 1))
        assertEquals(Triple(1404, 11, 29), calendar.gregorianToPersian(2026, 2, 20))
        assertEquals(Triple(1405, 8, 29), calendar.gregorianToPersian(2026, 11, 20))
    }

    @Test
    fun `every day of a year converts back to itself`() {
        val calendar = PersianCalendar()
        val start = java.time.LocalDate.of(2025, 1, 1)
        for (offset in 0L until 730L) {
            val day = start.plusDays(offset)
            val (y, m, d) = calendar.gregorianToPersian(day.year, day.monthValue - 1, day.dayOfMonth)
            assertEquals(day.toString(), Triple(day.year, day.monthValue - 1, day.dayOfMonth), calendar.persianToGregorian(y, m, d))
        }
    }
}
