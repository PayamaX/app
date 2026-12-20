package no1.payamax

import no1.payamax.utils.toEnglishDigits
import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishDigitsTest {
    @Test
    fun `Persian and Arabic digits become English`() {
        assertEquals("09123456789", "۰۹۱۲۳۴۵۶۷۸۹".toEnglishDigits())
        assertEquals("09123456789", "٠٩١٢٣٤٥٦٧٨٩".toEnglishDigits())
        assertEquals("+98 912", "+۹۸ ٩١2".toEnglishDigits())
    }

    @Test
    fun `other text is unchanged`() {
        assertEquals("سلام abc", "سلام abc".toEnglishDigits())
    }
}
