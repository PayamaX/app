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
    fun `test if parse detects iran prefix`() {
        assertEquals(98, 989123456789.cellNumber().prefix)
        assertEquals(9123456789, 989123456789.cellNumber().main)
    }

    @Test
    fun `test if parse skips no-prefixed number`() {
        assertEquals(null, 9123456789.cellNumber().prefix)
        assertEquals(9123456789, 9123456789.cellNumber().main)
    }

    @Test
    fun `international addresses keep any country code`() {
        assertEquals("+491701234567", "+491701234567".cellNumberOrNull()?.displayable())
        assertEquals("+491701234567", "00491701234567".cellNumberOrNull()?.displayable())
        assertEquals("+9647701234567", "+9647701234567".cellNumberOrNull()?.displayable())
    }

    @Test
    fun `iranian and local addresses parse as before`() {
        assertEquals("989123456789".toLong().cellNumber(), "+989123456789".cellNumberOrNull())
        assertEquals("09123456789".toLong().cellNumber(), "09123456789".cellNumberOrNull())
        assertEquals("30001234".toLong().cellNumber(), "30001234".cellNumberOrNull())
        assertEquals(null, "IRANCELL".cellNumberOrNull())
    }
}
