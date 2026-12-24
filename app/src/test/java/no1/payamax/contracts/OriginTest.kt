package no1.payamax.contracts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** How a sender is named and keyed. */
class OriginTest {
    private val iranian = "+989123456789".cellNumberOrNull()

    @Test
    fun `when a number has no country code, then it is shown without one, and a title is no number`() {
        // Arrange
        val nationalAddress = "09123456789"
        val titleAddress = "SHOP"

        // Act
        val national = nationalAddress.cellNumberOrNull()
        val title = titleAddress.cellNumberOrNull()

        // Assert
        assertEquals("9123456789", national!!.displayable())
        assertNull(title)
    }

    @Test
    fun `when a number starts with a country calling code, then that code is found`() {
        // Arrange
        val numbers = listOf("989123456789", "15551234567", "4915112345678", "971501234567", "0912", "12")

        // Act
        val codes = numbers.map { countryCallingCodeOf(it) }

        // Assert
        assertEquals(listOf("98", "1", "49", "971", null, null), codes)
    }
}
