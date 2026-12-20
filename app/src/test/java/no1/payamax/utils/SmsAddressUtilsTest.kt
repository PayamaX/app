package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which senders can be answered, how numbers are sent to, and how long a message is. */
class SmsAddressUtilsTest {
    @Test
    fun `formatting and direction marks are removed and digits made English`() {
        assertEquals("+989123456789", SmsAddressUtils.cleanAddress("\u2066+98 (912) 345-6789\u2069"))
        assertEquals("09123456789", SmsAddressUtils.cleanAddress("۰۹۱۲۳۴۵۶۷۸۹"))
        assertEquals("09123456789", SmsAddressUtils.cleanAddress("٠٩١٢٣٤٥٦٧٨٩"))
        assertEquals("", SmsAddressUtils.cleanAddress(null))
    }

    @Test
    fun `only numbers can be answered`() {
        assertTrue(SmsAddressUtils.canReplyToAddress("09123456789"))
        assertTrue(SmsAddressUtils.canReplyToAddress("+49 151 1234 5678"))
        assertTrue(SmsAddressUtils.canReplyToAddress("۳۰۰۰۱۲"))
        assertFalse(SmsAddressUtils.canReplyToAddress("IRANCELL"))
        assertFalse(SmsAddressUtils.canReplyToAddress("بانک"))
        assertFalse(SmsAddressUtils.canReplyToAddress("12"))
        assertFalse(SmsAddressUtils.canReplyToAddress(""))
    }

    @Test
    fun `Iranian numbers get back their leading zero or plus`() {
        assertEquals("09123456789", SmsAddressUtils.normalizeSmsDestination("9123456789"))
        assertEquals("+989123456789", SmsAddressUtils.normalizeSmsDestination("989123456789"))
        assertEquals("+4915112345678", SmsAddressUtils.normalizeSmsDestination("+49 151 12345678"))
    }

    @Test
    fun `Latin text fits 160 characters a part, Persian 70`() {
        assertEquals(SmsSegmentInfo(0, 160, 1, false), SmsAddressUtils.calculateSegmentInfo(""))
        assertEquals(1, SmsAddressUtils.calculateSegmentInfo("a".repeat(160)).segmentCount)
        val twoLatin = SmsAddressUtils.calculateSegmentInfo("a".repeat(161))
        assertEquals(2, twoLatin.segmentCount)
        assertEquals(306, twoLatin.maxPerSegment)
        val persian = SmsAddressUtils.calculateSegmentInfo("س".repeat(70))
        assertTrue(persian.isUnicode)
        assertEquals(70, persian.maxPerSegment)
        assertEquals(2, SmsAddressUtils.calculateSegmentInfo("س".repeat(71)).segmentCount)
    }
}
