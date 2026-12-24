package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The compact "seconds.nanoseconds" form used in reports. */
class InstantUtilityTest {
    @Test
    fun `when an instant is made compact and read again, then it is the same`() {
        // Arrange
        val instant = Instant.ofEpochSecond(1797803379, 5_000)

        // Act
        val compact = instant.toCompact()
        val compactByUtility = InstantUtility.toCompact(instant)
        val restored = InstantUtility.fromCompact(compact)

        // Assert
        assertEquals("1797803379.000005000", compact)
        assertEquals(compact, compactByUtility)
        assertEquals(instant, restored)
    }

    @Test
    fun `when a compact form is malformed, then it is refused`() {
        // Arrange
        val malformed = listOf("1797803379", "a.b", "1.2.3", "1.2000000000")

        // Act
        val errors = malformed.associateWith { runCatching { InstantUtility.fromCompact(it) }.exceptionOrNull() }

        // Assert
        errors.forEach { (text, error) -> assertTrue(text, error is IllegalArgumentException) }
    }
}
