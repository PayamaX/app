package no1.payamax.services

import no1.payamax.contracts.PayamakUsabilityClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PayamakNotificationPolicyTest {

    @Test
    fun `when a message is classified, then only important and usable ones notify`() {
        // Arrange
        val classes = PayamakUsabilityClass.entries

        // Act
        val notified = classes.filter { PayamakNotificationManager.shouldNotify(it) }

        // Assert
        assertEquals(listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable), notified)
    }

    @Test
    fun `when a message could not be classified, then it notifies`() {
        // Arrange
        val usabilityClass: PayamakUsabilityClass? = null

        // Act
        val notifies = PayamakNotificationManager.shouldNotify(usabilityClass)

        // Assert
        assertTrue(notifies)
    }
}
