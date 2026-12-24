package no1.payamax.model

import no1.payamax.TestMessages.fromContact
import no1.payamax.TestMessages.fromNumber
import no1.payamax.TestMessages.fromTitle
import no1.payamax.TestMessages.reviewable
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import org.junit.Assert.assertEquals
import org.junit.Test

/** Grouping messages into conversations. */
class ConversationTest {
    private fun keyOf(payamak: Payamak) = ownConversationOf(payamak).key

    @Test
    fun `when a number has its country code, then the key has it without the plus`() {
        // Arrange
        val spellings = listOf(
            fromNumber("+989123456789"), fromNumber("00989123456789"), fromNumber("989123456789"),
            // Sent messages keep the number as it was typed, which isn't parsed as a number.
            fromTitle("+98 912 345 6789"),
        )

        // Act
        val keys = spellings.map { keyOf(it) }

        // Assert
        assertEquals(List(4) { "989123456789" }, keys)
    }

    @Test
    fun `when a number has no country code, then none is assumed`() {
        // Arrange
        val messages = listOf(fromNumber("09123456789"), fromTitle("0912 345 6789"), fromNumber("01701234567"))

        // Act
        val keys = messages.map { keyOf(it) }

        // Assert
        assertEquals(listOf("9123456789", "9123456789", "1701234567"), keys)
    }

    @Test
    fun `when the sender is a contact, then the key is the number, even a short one`() {
        // Arrange
        val mobile = fromContact("Ali", "09123456789")
        val short = fromContact("Ali", "3000")

        // Act
        val keys = listOf(keyOf(mobile), keyOf(short))

        // Assert
        assertEquals(listOf("9123456789", "3000"), keys)
    }

    @Test
    fun `when numbers of two countries end alike, then their keys differ by country code`() {
        // Arrange
        val iranian = fromNumber("+989123456789")
        val german = fromNumber("+499123456789")

        // Act
        val keys = listOf(keyOf(iranian), keyOf(german))

        // Assert
        assertEquals(listOf("989123456789", "499123456789"), keys)
    }

    @Test
    fun `when the sender has a title, then the key is the title whatever its case`() {
        // Arrange
        val messages = listOf(fromTitle(" BANK "), fromTitle("Bank"), fromTitle("Bank1234567"))

        // Act
        val keys = messages.map { keyOf(it) }

        // Assert
        assertEquals(listOf("bank", "bank", "bank1234567"), keys)
    }

    @Test
    fun `when messages have no sender, then each has its own key`() {
        // Arrange
        val first = fromTitle("", id = 1)
        val second = fromTitle("", id = 2)

        // Act
        val keys = setOf(keyOf(first), keyOf(second))

        // Assert
        assertEquals(2, keys.size)
    }

    @Test
    fun `when the last message has a category, then the conversation has it too`() {
        // Arrange
        val message = reviewable(fromTitle("SHOP", "sale"), PayamakUsabilityClass.Spam)

        // Act
        val t = conversationOf(message)

        // Assert
        assertEquals(PayamakUsabilityClass.Spam, t.lastPayamak.pp.activeUsabilityClass)
    }
}
