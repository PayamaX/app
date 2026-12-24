package no1.payamax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationIdTest {
    private val iranian = ConversationId("989123456789", 98)
    private val german = ConversationId("499123456789", 49)

    @Test
    fun `when an address has a country code, then the key has it without the plus`() {
        // Arrange
        val addresses = listOf("+989123456789", "00989123456789", "989123456789", "+98 912 345-6789")

        // Act
        val ids = addresses.map { conversationIdOf(it) }

        // Assert
        assertEquals(List(4) { iranian }, ids)
    }

    @Test
    fun `when an address has no country code, then none is assumed`() {
        // Arrange
        val addresses = listOf("09123456789", "0912 345 6789", "3000", " BANK ", "Bank1234567")

        // Act
        val ids = addresses.map { conversationIdOf(it) }

        // Assert
        assertEquals(listOf("9123456789", "9123456789", "3000", "bank", "bank1234567"), ids.map { it.key })
        assertTrue(ids.all { it.countryCode == null })
    }

    @Test
    fun `when exactly one conversation has the number with a country code, then it is joined`() {
        // Arrange
        val unresolved = mapOf("9123456789" to listOf("+4915112345678"))

        // Act
        val resolved = resolveConversations(unresolved, listOf(iranian))

        // Assert
        assertEquals("the SIM doesn't matter then", mapOf("9123456789" to iranian), resolved)
    }

    @Test
    fun `when several conversations have the number, then none is joined`() {
        // Arrange
        val unresolved = mapOf("9123456789" to listOf("+989121112233"))

        // Act
        val resolved = resolveConversations(unresolved, listOf(iranian, german))

        // Assert
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun `when no conversation has the number, then the SIM's country code is used`() {
        // Arrange
        val unresolved = mapOf("1701234567" to listOf(null, "+4915112345678"))

        // Act
        val resolved = resolveConversations(unresolved, listOf(iranian))

        // Assert
        assertEquals(mapOf("1701234567" to ConversationId("491701234567", 49)), resolved)
    }

    @Test
    fun `when neither a conversation nor the SIM's number is known, then the number stays as it is`() {
        // Arrange
        val unresolved = mapOf("1701234567" to listOf(null, null))

        // Act
        val resolved = resolveConversations(unresolved, listOf(iranian))

        // Assert
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun `when a short code only ends like someone's number, then it doesn't join them`() {
        // Arrange
        val person = ConversationId("989121237071", 98)

        // Act
        val resolved = resolveConversations(mapOf("7071" to listOf(null)), listOf(person))

        // Assert
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun `when the country code is known, then the number to dial has it, else it is as written`() {
        // Arrange
        val german = conversationIdOf("+491701234567")
        val withoutCode = conversationIdOf("01701234567")
        val written = "01701234567"

        // Act
        val numbers = listOf(german.numberToDial(written), withoutCode.numberToDial(written), withoutCode.numberToDial(null))

        // Assert
        assertEquals(listOf("+491701234567", "01701234567", "1701234567"), numbers)
    }
}
