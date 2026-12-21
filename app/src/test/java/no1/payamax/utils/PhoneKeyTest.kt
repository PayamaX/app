package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneKeyTest {

    @Test
    fun `when a number is written nationally or internationally, then it gets the same key`() {
        // Arrange
        val spellings = listOf("09123456789", "+989123456789", "00989123456789", "0912 345 6789", "9123456789")

        // Act
        val keys = spellings.map { phoneKey(it) }.toSet()

        // Assert
        assertEquals(setOf("9123456789"), keys)
    }

    @Test
    fun `when a number has Persian digits, then it gets the key of its English digits`() {
        // Arrange
        val persian = "۰۹۱۲۳۴۵۶۷۸۹"

        // Act
        val key = phoneKey(persian)

        // Assert
        assertEquals("9123456789", key)
    }

    @Test
    fun `when a number is short, then all its digits are the key`() {
        // Arrange
        val shortCode = "30001234"

        // Act
        val key = phoneKey(shortCode)

        // Assert
        assertEquals("30001234", key)
    }

    @Test
    fun `when a sender has fewer than three digits, then it has no key`() {
        // Arrange
        val senders = listOf("Snapp", "12", "")

        // Act
        val keys = senders.map { phoneKey(it) }

        // Assert
        assertEquals(listOf<String?>(null, null, null), keys)
        assertNull(phoneKey("A1"))
    }
}
