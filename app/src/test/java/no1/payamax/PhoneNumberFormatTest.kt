package no1.payamax

import no1.payamax.utils.formatPhoneForDisplay
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneNumberFormatTest {
    private fun shown(text: String) = formatPhoneForDisplay(text).replace(' ', ' ')

    @Test
    fun `when an Iranian mobile number has a country code, then the code is in parentheses`() {
        // Arrange
        val number = "+989123456789"

        // Act
        val text = shown(number)

        // Assert
        assertEquals("(+98) 912 345 6789", text)
    }

    @Test
    fun `when an Iranian landline has a country code, then it is grouped by area code`() {
        // Arrange
        val number = "+982112345678"

        // Act
        val text = shown(number)

        // Assert
        assertEquals("(+98) 21 1234 5678", text)
    }

    @Test
    fun `when a number has no country code, then it is grouped without parentheses`() {
        // Arrange
        val numbers = listOf("09123456789", "9123456789", "02112345678")

        // Act
        val texts = numbers.map { shown(it) }

        // Assert
        assertEquals(listOf("0912 345 6789", "912 345 6789", "021 1234 5678"), texts)
    }

    @Test
    fun `when a number is a service number, then it is grouped in fours`() {
        // Arrange
        val number = "3000123456"

        // Act
        val text = shown(number)

        // Assert
        assertEquals("3000 1234 56", text)
    }

    @Test
    fun `when the sender is a name or short code, then it is left unchanged`() {
        // Arrange
        val senders = listOf("Bank Melli", "بانک ملت", "10004")

        // Act
        val texts = senders.map { shown(it) }

        // Assert
        assertEquals(senders, texts)
    }

    @Test
    fun `when a number is grouped, then its groups can't break across lines`() {
        // Arrange
        val number = "+989123456789"

        // Act
        val text = formatPhoneForDisplay(number)

        // Assert
        assertEquals(false, text.contains(' '))
    }

    @Test
    fun `when a number is from another country, then its country code is in parentheses`() {
        // Arrange
        val numbers = listOf("+491701234567", "+4915112345678", "+14155552671", "+447911123456")

        // Act
        val texts = numbers.map { shown(it) }

        // Assert
        assertEquals(
            listOf("(+49) 170 123 4567", "(+49) 151 1234 5678", "(+1) 415 555 2671", "(+44) 791 112 3456"),
            texts
        )
    }
}
