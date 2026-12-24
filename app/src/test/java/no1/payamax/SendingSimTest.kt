package no1.payamax

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.model.defaultSendingSim
import org.junit.Assert.assertEquals
import org.junit.Test

class SendingSimTest {
    private fun message(id: Long, subId: Int, type: Int = Payamak.MESSAGE_TYPE_INBOX) =
        Payamak(id, received = id, origin = Origin(null, "Shop", null), body = "", type = type, subId = subId)

    @Test
    fun `when the last message has a usable SIM, then that SIM is used, whether it was sent or received`() {
        // Arrange
        val inserted = setOf(2, 4)
        val lastReceived = listOf(message(3, 4), message(2, 2))
        val lastSent = listOf(message(3, 2, Payamak.MESSAGE_TYPE_SENT), message(2, 4))

        // Act
        val afterReceiving = defaultSendingSim(lastReceived, inserted::contains)
        val afterSending = defaultSendingSim(lastSent, inserted::contains)

        // Assert
        assertEquals(4, afterReceiving)
        assertEquals(2, afterSending)
    }

    @Test
    fun `when the last messages have no usable SIM, then they are skipped`() {
        // Arrange
        val inserted = setOf(2)
        val messages = listOf(message(4, Payamak.NO_SIM), message(3, 7), message(2, 2))

        // Act
        val sim = defaultSendingSim(messages, inserted::contains)

        // Assert
        assertEquals(2, sim)
    }

    @Test
    fun `when no message has a usable SIM, then the phone's default SIM is used`() {
        // Arrange
        val removedSimOnly = listOf(message(1, 7))

        // Act
        val withRemovedSim = defaultSendingSim(removedSimOnly, setOf(2)::contains)
        val withoutMessages = defaultSendingSim(emptyList()) { true }

        // Assert
        assertEquals(Payamak.NO_SIM, withRemovedSim)
        assertEquals(Payamak.NO_SIM, withoutMessages)
    }
}
