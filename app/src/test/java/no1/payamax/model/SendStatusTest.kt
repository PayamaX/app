package no1.payamax.model

import no1.payamax.R
import no1.payamax.composables.sendStatusLabel
import no1.payamax.contracts.Payamak
import org.junit.Assert.assertEquals
import org.junit.Test

class SendStatusTest {

    @Test
    fun `when a sent message has a completed delivery report, then it is delivered`() {
        // Arrange
        val completed = 0

        // Act
        val status = sendStatusOf(Payamak.MESSAGE_TYPE_SENT, completed)

        // Assert
        assertEquals(SmsSendStatus.DELIVERED, status)
    }

    @Test
    fun `when a sent message has no or a pending delivery report, then it is sent`() {
        // Arrange
        val reports = listOf(null, -1, 32, 64)

        // Act
        val statuses = reports.map { sendStatusOf(Payamak.MESSAGE_TYPE_SENT, it) }

        // Assert
        assertEquals(List(4) { SmsSendStatus.SENT }, statuses)
    }

    @Test
    fun `when a message is waiting, failed or received, then its status follows its type`() {
        // Arrange
        val types = listOf(Payamak.MESSAGE_TYPE_OUTBOX, Payamak.MESSAGE_TYPE_QUEUED, Payamak.MESSAGE_TYPE_FAILED, Payamak.MESSAGE_TYPE_INBOX)

        // Act
        val statuses = types.map { sendStatusOf(it, 0) }

        // Assert
        assertEquals(listOf(SmsSendStatus.SENDING, SmsSendStatus.SENDING, SmsSendStatus.FAILED, SmsSendStatus.NONE), statuses)
    }

    @Test
    fun `when labelling a status, then sending, sent and delivered each get their own text`() {
        // Arrange
        val statuses = listOf(SmsSendStatus.SENDING, SmsSendStatus.SENT, SmsSendStatus.DELIVERED)

        // Act
        val labels = statuses.map { sendStatusLabel(it) }

        // Assert
        assertEquals(listOf(R.string.sms_status_sending, R.string.sms_status_sent, R.string.sms_status_delivered), labels)
    }
}
