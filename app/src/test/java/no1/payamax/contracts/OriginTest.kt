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
    fun `the contact name comes first, then the title, then the number`() {
        assertEquals("Ali", Origin(iranian, "BANK", Contact(1, "Ali")).displayable())
        assertEquals("BANK", Origin(iranian, "BANK", null).displayable())
        assertEquals("+989123456789", Origin(iranian, null, null).displayable())
        assertEquals("?", Origin(null, null, null).displayable())
    }

    @Test
    fun `the sender key ignores the contact`() {
        assertEquals("+989123456789", Origin(iranian, null, Contact(1, "Ali")).origin())
        assertEquals("BANK", Origin(null, "BANK", null).origin())
        assertEquals("?", Origin(null, null, null).origin())
    }

    @Test
    fun `national numbers are shown without a country code`() {
        assertEquals("9123456789", "09123456789".cellNumberOrNull()!!.displayable())
        assertNull("SHOP".cellNumberOrNull())
    }

    @Test
    fun `a rate must be between 0 and 1`() {
        assertThrows(IllegalArgumentException::class.java) { UsabilityRate(-0.1) }
        assertThrows(IllegalArgumentException::class.java) { UsabilityRate(1.1) }
        assertEquals(1.0, UsabilityRate(1.0).probability, 0.0)
    }

    @Test
    fun `everything but received messages counts as outgoing`() {
        val origin = Origin(null, "X", null)
        assertFalse(Payamak(1, 1, origin, "", Payamak.MESSAGE_TYPE_INBOX).isOutgoing)
        for (type in listOf(Payamak.MESSAGE_TYPE_SENT, Payamak.MESSAGE_TYPE_OUTBOX, Payamak.MESSAGE_TYPE_FAILED, Payamak.MESSAGE_TYPE_QUEUED)) {
            assertTrue(Payamak(1, 1, origin, "", type).isOutgoing)
        }
    }

    @Test
    fun `country calling codes`() {
        assertEquals("98", countryCallingCodeOf("989123456789"))
        assertEquals("1", countryCallingCodeOf("15551234567"))
        assertEquals("49", countryCallingCodeOf("4915112345678"))
        assertEquals("971", countryCallingCodeOf("971501234567"))
        assertNull(countryCallingCodeOf("0912"))
        assertNull(countryCallingCodeOf("12"))
    }
}
