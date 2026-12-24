package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** Digits in the app's languages, and the phone number checks. */
class DigitsTest {
    @Test
    fun `when digits are shown, then they follow the language`() {
        // Arrange
        val text = "12:30"

        // Act
        val persian = text.localizedDigits(AppLanguage.PERSIAN)
        val english = text.localizedDigits(AppLanguage.ENGLISH)

        // Assert
        assertEquals("۱۲:۳۰", persian)
        assertEquals("12:30", english)
    }

    @Test
    fun `when digits are made Persian and English again, then they are the same as before`() {
        // Arrange
        val digits = "09123456789"

        // Act
        val persian = digits.toPersianDigits()
        val english = persian.toEnglishDigits()

        // Assert
        assertEquals("۰۹۱۲۳۴۵۶۷۸۹", persian)
        assertEquals("09123456789", english)
    }

    @Test
    fun `when text is not a full number, then it is no phone number`() {
        // Arrange
        val texts = listOf("+989123456789", " 09123456789 ", "BANK", "700")

        // Act
        val results = texts.map { isPhoneNumber(it) }

        // Assert
        assertEquals(listOf(true, true, false, false), results)
    }

    @Test
    fun `when a number lacks its leading zero or a digit, then it is not valid`() {
        // Arrange
        val mobileInputs = listOf("09123456789", "0912345678", "9123456789")
        val phoneInputs = listOf("02188776655", "2188776655")

        // Act
        val mobiles = mobileInputs.map { it.isValidMobile() }
        val phones = phoneInputs.map { it.isValidPhone() }

        // Assert
        assertEquals(listOf(true, false, false), mobiles)
        assertEquals(listOf(true, false), phones)
    }
}
