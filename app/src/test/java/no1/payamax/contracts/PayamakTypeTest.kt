package no1.payamax.contracts

import org.junit.Assert.assertEquals
import org.junit.Test

class PayamakTypeTest {

    @Test
    fun `when a provider type number is known, then its name is used`() {
        // Arrange
        val codes = listOf(1, 2, 3, 4, 5, 6)

        // Act
        val names = codes.map { PayamakType.of(it).name }

        // Assert
        assertEquals(listOf("Inbox", "Sent", "Draft", "Outbox", "Failed", "Queued"), names)
    }

    @Test
    fun `when a provider type number is unknown, then it is Other`() {
        // Arrange
        val codes = listOf(0, 7, -3)

        // Act
        val types = codes.map { PayamakType.of(it) }

        // Assert
        assertEquals(List(3) { PayamakType.Other }, types)
    }

    @Test
    fun `when a type is stored and read back, then the message keeps its provider number`() {
        // Arrange
        val codes = listOf(1, 2, 3, 4, 5, 6)

        // Act
        val readBack = codes.map { PayamakType.of(it).code }

        // Assert
        assertEquals(codes, readBack)
    }
}
