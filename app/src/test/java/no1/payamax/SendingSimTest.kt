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
    fun `the SIM of the last message is used, whether it was sent or received`() {
        val inserted = setOf(2, 4)
        assertEquals(4, defaultSendingSim(listOf(message(3, 4), message(2, 2)), inserted::contains))
        assertEquals(2, defaultSendingSim(listOf(message(3, 2, Payamak.MESSAGE_TYPE_SENT), message(2, 4)), inserted::contains))
    }

    @Test
    fun `messages without a usable SIM are skipped`() {
        val inserted = setOf(2)
        val messages = listOf(message(4, Payamak.NO_SIM), message(3, 7), message(2, 2))
        assertEquals(2, defaultSendingSim(messages, inserted::contains))
    }

    @Test
    fun `the phone's default SIM is used when no message has a usable one`() {
        assertEquals(Payamak.NO_SIM, defaultSendingSim(listOf(message(1, 7)), setOf(2)::contains))
        assertEquals(Payamak.NO_SIM, defaultSendingSim(emptyList()) { true })
    }
}
