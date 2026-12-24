package no1.payamax

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.SmsSendStatus
import no1.payamax.model.mergeConversation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversationMergeTest {
    private fun payamak(id: Long, at: Long, type: Int = Payamak.MESSAGE_TYPE_INBOX, body: String = "m$id") =
        Payamak(id, at, Origin(null, "Snapp", null), body, type)

    private fun message(
        id: Long, at: Long, type: Int = Payamak.MESSAGE_TYPE_INBOX, body: String = "m$id",
        status: SmsSendStatus = SmsSendStatus.NONE,
    ) = ReviewableProcessedPayamak(
        ProcessedPayamakModel(
            id, payamak(id, at, type, body), Usability(PayamakUsabilityClass.Usable, UsabilityRate(0.8), emptyList())
        ), false, status
    )

    private fun List<ReviewableProcessedPayamak>.ids() = map { it.pp.id }

    private val sent = Payamak.MESSAGE_TYPE_SENT

    @Test
    fun `when messages arrived and others were deleted, then the new ones are added and the deleted ones dropped`() {
        // Arrange
        val current = listOf(message(3, 300), message(2, 200), message(1, 100))
        val stored = listOf(message(4, 400), message(3, 300), message(1, 100))

        // Act
        val merged = mergeConversation(current, stored)

        // Assert
        assertEquals(listOf(4L, 3L, 1L), merged.ids())
    }

    @Test
    fun `when older pages were loaded meanwhile, then they are kept`() {
        // Arrange
        val current = listOf(message(3, 300), message(2, 200), message(1, 100))
        val stored = listOf(message(4, 400), message(3, 300))

        // Act
        val merged = mergeConversation(current, stored)

        // Assert
        assertEquals(listOf(4L, 3L, 2L, 1L), merged.ids())
    }

    @Test
    fun `when a message sent here is stored, then the stored copy replaces it`() {
        // Arrange
        val current = listOf(
            message(-2, 10_000, Payamak.MESSAGE_TYPE_OUTBOX, "ok", SmsSendStatus.SENDING),
            message(-1, 9_000, sent, "ok", SmsSendStatus.SENT),
            message(1, 100),
        )
        val stored = listOf(message(2, 9_500, sent, "ok", SmsSendStatus.SENT), message(1, 100))

        // Act
        val merged = mergeConversation(current, stored)

        // Assert
        assertEquals("one copy replaces one message", 3, merged.size)
        assertEquals(1, merged.count { it.pp.id < 0 })
    }

    @Test
    fun `when an older message has the same text, then it is not taken for the stored copy`() {
        // Arrange
        val current = listOf(message(-1, 10_000, Payamak.MESSAGE_TYPE_OUTBOX, "ok", SmsSendStatus.SENDING), message(5, 100, sent, "ok"))
        val stored = listOf(message(5, 100, sent, "ok"))

        // Act
        val merged = mergeConversation(current, stored)

        // Assert
        assertEquals(listOf(-1L, 5L), merged.ids())
    }

    @Test
    fun `when a failed message is being sent again, then it stays in progress`() {
        // Arrange
        val current = listOf(message(1, 100, Payamak.MESSAGE_TYPE_OUTBOX, status = SmsSendStatus.SENDING))
        val stored = listOf(message(1, 100, Payamak.MESSAGE_TYPE_FAILED, status = SmsSendStatus.FAILED))

        // Act
        val merged = mergeConversation(current, stored)

        // Assert
        assertEquals(SmsSendStatus.SENDING, merged.single().sendStatus)
    }


    @Test
    fun `when a sent message's delivery report arrives, then the conversation shows it delivered`() {
        // Arrange
        val current = listOf(message(5, 500, sent, status = SmsSendStatus.SENT))
        val stored = listOf(message(5, 500, sent, status = SmsSendStatus.DELIVERED))

        // Act
        val merged = mergeConversation(current, stored)

        // Assert
        assertEquals(SmsSendStatus.DELIVERED, merged.single().sendStatus)
    }
}
