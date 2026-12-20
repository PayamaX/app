package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

/** The compact "seconds.nanoseconds" form used in reports. */
class InstantUtilityTest {
    @Test
    fun `instants survive the compact form`() {
        val instant = Instant.ofEpochSecond(1797803379, 5_000)
        assertEquals("1797803379.000005000", instant.toCompact())
        assertEquals(instant.toCompact(), InstantUtility.toCompact(instant))
        assertEquals(instant, InstantUtility.fromCompact(instant.toCompact()))
    }

    @Test
    fun `malformed compact forms are refused`() {
        for (bad in listOf("1797803379", "a.b", "1.2.3", "1.2000000000")) {
            assertThrows(bad, IllegalArgumentException::class.java) { InstantUtility.fromCompact(bad) }
        }
    }
}
