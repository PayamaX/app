package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Digits in the app's languages, and the phone number checks. */
class DigitsTest {
    @Test
    fun `digits follow the language`() {
        assertEquals("۱۲:۳۰", "12:30".localizedDigits(AppLanguage.PERSIAN))
        assertEquals("12:30", "12:30".localizedDigits(AppLanguage.ENGLISH))
    }

    @Test
    fun `Persian digits there and back`() {
        assertEquals("۰۹۱۲۳۴۵۶۷۸۹", "09123456789".toPersianDigits())
        assertEquals("09123456789", "09123456789".toPersianDigits().toEnglishDigits())
    }

    @Test
    fun `only numbers are grouped as phone numbers`() {
        assertTrue(isPhoneNumber("+989123456789"))
        assertTrue(isPhoneNumber(" 09123456789 "))
        assertFalse(isPhoneNumber("BANK"))
        assertFalse(isPhoneNumber("700"))
    }

    @Test
    fun `mobile and phone checks`() {
        assertTrue("09123456789".isValidMobile())
        assertFalse("0912345678".isValidMobile())
        assertFalse("9123456789".isValidMobile())
        assertTrue("02188776655".isValidPhone())
        assertFalse("2188776655".isValidPhone())
    }
}
