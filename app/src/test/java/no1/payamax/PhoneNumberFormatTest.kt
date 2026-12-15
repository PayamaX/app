package no1.payamax

import no1.payamax.utils.formatPhoneForDisplay
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneNumberFormatTest {
    private fun shown(text: String) = formatPhoneForDisplay(text).replace(' ', ' ')

    @Test
    fun `iranian mobile with country code puts the code in parentheses`() {
        assertEquals("(+98) 912 345 6789", shown("+989123456789"))
    }

    @Test
    fun `iranian landline with country code is grouped by area code`() {
        assertEquals("(+98) 21 1234 5678", shown("+982112345678"))
    }

    @Test
    fun `national numbers are grouped without parentheses`() {
        assertEquals("0912 345 6789", shown("09123456789"))
        assertEquals("912 345 6789", shown("9123456789"))
        assertEquals("021 1234 5678", shown("02112345678"))
    }

    @Test
    fun `service numbers are grouped in fours and other countries get their code in parentheses`() {
        assertEquals("3000 1234 56", shown("300012345"+"6"))
        assertEquals("(+44) 791 112 3456", shown("+447911123456"))
    }

    @Test
    fun `names and short codes are left unchanged`() {
        assertEquals("Bank Melli", shown("Bank Melli"))
        assertEquals("بانک ملت", shown("بانک ملت"))
        assertEquals("10004", shown("10004"))
    }

    @Test
    fun `groups never break across lines`() {
        assertEquals(false, formatPhoneForDisplay("+989123456789").contains(' '))
    }

    @Test
    fun `german numbers get their country code in parentheses`() {
        assertEquals("(+49) 170 123 4567", shown("+491701234567"))
        assertEquals("(+49) 151 1234 5678", shown("+4915112345678"))
        assertEquals("(+1) 415 555 2671", shown("+14155552671"))
    }
}
