package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** Which senders can be answered, how numbers are sent to, and how long a message is. */
class SmsAddressUtilsTest {
    @Test
    fun `when an address is cleaned, then formatting and direction marks are removed and digits made English`() {
        // Arrange
        val addresses = listOf("\u2066+98 (912) 345-6789\u2069", "۰۹۱۲۳۴۵۶۷۸۹", "٠٩١٢٣٤٥٦٧٨٩", null)

        // Act
        val cleaned = addresses.map { SmsAddressUtils.cleanAddress(it) }

        // Assert
        assertEquals(listOf("+989123456789", "09123456789", "09123456789", ""), cleaned)
    }

    @Test
    fun `when an address is not a number, then it can't be answered`() {
        // Arrange
        val numbers = listOf("09123456789", "+49 151 1234 5678", "۳۰۰۰۱۲")
        val others = listOf("IRANCELL", "بانک", "12", "")

        // Act
        val answerable = (numbers + others).filter { SmsAddressUtils.canReplyToAddress(it) }

        // Assert
        assertEquals(numbers, answerable)
    }

    @Test
    fun `when a number is sent to, then it gets back its leading zero or plus`() {
        // Arrange
        val numbers = listOf("9123456789", "989123456789", "+49 151 12345678")

        // Act
        val destinations = numbers.map { SmsAddressUtils.normalizeSmsDestination(it) }

        // Assert
        assertEquals(listOf("09123456789", "+989123456789", "+4915112345678"), destinations)
    }

    @Test
    fun `when text is split into parts, then Latin fits 160 characters a part and Persian 70`() {
        // Arrange
        val latin = "a"
        val persian = "س"

        // Act
        val empty = SmsAddressUtils.calculateSegmentInfo("")
        val oneLatin = SmsAddressUtils.calculateSegmentInfo(latin.repeat(160))
        val twoLatin = SmsAddressUtils.calculateSegmentInfo(latin.repeat(161))
        val onePersian = SmsAddressUtils.calculateSegmentInfo(persian.repeat(70))
        val twoPersian = SmsAddressUtils.calculateSegmentInfo(persian.repeat(71))

        // Assert
        assertEquals(SmsSegmentInfo(0, 160, 1, false), empty)
        assertEquals(1, oneLatin.segmentCount)
        assertEquals(2, twoLatin.segmentCount)
        assertEquals(306, twoLatin.maxPerSegment)
        assertTrue(onePersian.isUnicode)
        assertEquals(70, onePersian.maxPerSegment)
        assertEquals(2, twoPersian.segmentCount)
    }
}
