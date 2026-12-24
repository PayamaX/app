package no1.payamax

import no1.payamax.utils.toEnglishDigits
import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishDigitsTest {
    @Test
    fun `when text has Persian or Arabic digits, then they become English`() {
        // Arrange
        val texts = listOf("۰۹۱۲۳۴۵۶۷۸۹", "٠٩١٢٣٤٥٦٧٨٩", "+۹۸ ٩١2")

        // Act
        val english = texts.map { it.toEnglishDigits() }

        // Assert
        assertEquals(listOf("09123456789", "09123456789", "+98 912"), english)
    }

    @Test
    fun `when text has no digits, then it is unchanged`() {
        // Arrange
        val text = "سلام abc"

        // Act
        val english = text.toEnglishDigits()

        // Assert
        assertEquals("سلام abc", english)
    }
}
