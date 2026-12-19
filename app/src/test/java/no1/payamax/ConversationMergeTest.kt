package no1.payamax

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.model.Conversation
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
    fun `new messages are added and deleted ones dropped`() {
        val current = listOf(message(3, 300), message(2, 200), message(1, 100))
        val stored = listOf(message(4, 400), message(3, 300), message(1, 100))
        assertEquals(listOf(4L, 3L, 1L), mergeConversation(current, stored).ids())
    }

    @Test
    fun `pages loaded meanwhile are kept`() {
        val current = listOf(message(3, 300), message(2, 200), message(1, 100))
        assertEquals(listOf(4L, 3L, 2L, 1L), mergeConversation(current, listOf(message(4, 400), message(3, 300))).ids())
    }

    @Test
    fun `the stored copy replaces the message sent here`() {
        val current = listOf(
            message(-2, 10_000, Payamak.MESSAGE_TYPE_OUTBOX, "ok", SmsSendStatus.SENDING),
            message(-1, 9_000, sent, "ok", SmsSendStatus.SENT),
            message(1, 100),
        )
        val stored = listOf(message(2, 9_500, sent, "ok", SmsSendStatus.SENT), message(1, 100))
        assertEquals("one copy replaces one message", 3, mergeConversation(current, stored).size)
        assertEquals(1, mergeConversation(current, stored).count { it.pp.id < 0 })
    }

    @Test
    fun `an older message with the same text is not a copy`() {
        val current = listOf(message(-1, 10_000, Payamak.MESSAGE_TYPE_OUTBOX, "ok", SmsSendStatus.SENDING), message(5, 100, sent, "ok"))
        assertEquals(listOf(-1L, 5L), mergeConversation(current, listOf(message(5, 100, sent, "ok"))).ids())
    }

    @Test
    fun `a message being sent again stays in progress`() {
        val failed = Payamak.MESSAGE_TYPE_FAILED
        val current = listOf(message(1, 100, Payamak.MESSAGE_TYPE_OUTBOX, status = SmsSendStatus.SENDING))
        val merged = mergeConversation(current, listOf(message(1, 100, failed, status = SmsSendStatus.FAILED)))
        assertEquals(SmsSendStatus.SENDING, merged.single().sendStatus)
    }

    @Test
    fun `a received message dated before the last sent one becomes the latest received`() {
        val known = Conversation(payamak(1, 100), lastSent = payamak(2, 300, sent))
        val updated = known.withEarlier(payamak(3, 290))!!
        assertEquals(3L, updated.message.id)
        assertEquals(2L, updated.newest.id)
        assertNull(known.withEarlier(payamak(4, 50)))
        assertNull(known.withEarlier(payamak(5, 290, sent)))
    }
}
