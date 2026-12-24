package no1.payamax

import no1.payamax.contracts.cellNumber
import no1.payamax.contracts.cellNumberOrNull
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class CellNumberTest {
    @Test
    fun `when a number starts with 98, then it is read as the country code of Iran`() {
        // Arrange
        val digits = 989123456789

        // Act
        val number = digits.cellNumber()

        // Assert
        assertEquals(98, number.prefix)
        assertEquals(9123456789, number.main)
    }

    @Test
    fun `when a number has no country code, then its prefix is null`() {
        // Arrange
        val digits = 9123456789

        // Act
        val number = digits.cellNumber()

        // Assert
        assertEquals(null, number.prefix)
        assertEquals(9123456789, number.main)
    }

    @Test
    fun `when an address starts with + or 00, then any country code is kept`() {
        // Arrange
        val addresses = listOf("+491701234567", "00491701234567", "+9647701234567")

        // Act
        val shown = addresses.map { it.cellNumberOrNull()?.displayable() }

        // Assert
        assertEquals(listOf("+491701234567", "+491701234567", "+9647701234567"), shown)
    }

    @Test
    fun `when an address is Iranian or local, then it is the same number as its digits, and a title is none`() {
        // Arrange
        val addresses = listOf("+989123456789", "09123456789", "30001234", "IRANCELL")

        // Act
        val numbers = addresses.map { it.cellNumberOrNull() }

        // Assert
        assertEquals(
            listOf(989123456789.cellNumber(), 9123456789.cellNumber(), 30001234L.cellNumber(), null),
            numbers
        )
    }
}
