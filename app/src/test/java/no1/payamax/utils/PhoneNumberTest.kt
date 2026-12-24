package no1.payamax.utils

import no1.payamax.contracts.CellNumber
import no1.payamax.contracts.Contact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberTest {

    private fun same(first: String, second: String): Boolean =
        phoneNumberOf(first)!!.isSameNumberAs(phoneNumberOf(second)!!)

    private fun phoneBook(vararg saved: Pair<String, String>) =
        PhoneBook(saved.mapIndexed { index, (number, name) -> phoneNumberOf(number)!! to Contact(index + 1L, name) })

    private fun PhoneBook.nameOf(address: String): String? = contactWith(phoneNumberOf(address)!!)?.name

    @Test
    fun `when a number is written in different ways, then its country code and plain number are found`() {
        // Arrange
        val withCode = listOf("+989123456789", "00989123456789", "989123456789", "+98 912-345-6789", "+98 (0)912 345 6789")
        val withoutCode = listOf("09123456789", "0912 345 6789", "9123456789", "0912.345.6789", "۰۹۱۲۳۴۵۶۷۸۹")

        // Act
        val numbersWithCode = withCode.map { phoneNumberOf(it) }.toSet()
        val numbersWithoutCode = withoutCode.map { phoneNumberOf(it) }.toSet()

        // Assert
        assertEquals(setOf(CellNumber(98, 9123456789)), numbersWithCode)
        assertEquals(setOf(CellNumber(null, 9123456789)), numbersWithoutCode)
    }

    @Test
    fun `when a sender is a title or has fewer than three digits, then it is no phone number`() {
        // Arrange
        val senders = listOf("Snapp", "Bank24365", "12", "")

        // Act
        val numbers = senders.map { phoneNumberOf(it) }

        // Assert
        assertEquals(listOf<CellNumber?>(null, null, null, null), numbers)
    }

    @Test
    fun `when the plain numbers are equal, then they match unless both have a country code and these differ`() {
        // Arrange
        val iranian = "+989123456789"

        // Act
        val sameCode = same(iranian, "00989123456789")
        val secondWithoutCode = same(iranian, "09123456789")
        val firstWithoutCode = same("09123456789", iranian)
        val bothWithoutCode = same("09123456789", "9123456789")
        val otherCode = same(iranian, "+499123456789")

        // Assert
        assertTrue(sameCode)
        assertTrue(secondWithoutCode)
        assertTrue(firstWithoutCode)
        assertTrue(bothWithoutCode)
        assertFalse(otherCode)
    }

    @Test
    fun `when numbers only end alike, then they don't match`() {
        // Arrange
        val german = "+4915112345678"

        // Act
        val lastTenDigits = same(german, "5112345678")
        val lastSevenDigits = same("+989123456789", "3456789")

        // Assert
        assertFalse(lastTenDigits)
        assertFalse(lastSevenDigits)
    }

    @Test
    fun `when two contacts have the number with different country codes, then each address finds its own`() {
        // Arrange
        val phoneBook = phoneBook("+989123456789" to "Iran", "+499123456789" to "Germany")

        // Act
        val names = listOf("+989123456789", "+499123456789", "+339123456789").map { phoneBook.nameOf(it) }

        // Assert
        assertEquals(listOf("Iran", "Germany", null), names)
    }

    @Test
    fun `when several contacts match, then the one with the same country code comes first`() {
        // Arrange
        val phoneBook = phoneBook("+989123456789" to "With code", "09123456789" to "Without code", "09123456789" to "Second")

        // Act
        val names = listOf("+989123456789", "9123456789", "+499123456789").map { phoneBook.nameOf(it) }

        // Assert
        assertEquals(listOf("With code", "Without code", "Without code"), names)
        assertNull(phoneBook.nameOf("30001234"))
    }
}
