package no1.payamax

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.model.ConversationId
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.threadOf
import no1.payamax.modules.payamak.StoredConversation
import no1.payamax.utils.CONVERSATION_TYPES_SELECTION
import no1.payamax.utils.conversationSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsConversationsTest {
    private fun payamak(id: Long, body: String, type: Int) =
        Payamak(id, received = id, origin = Origin(null, "Snapp", null), body = body, type = type)

    private val received = ReviewableProcessedPayamak(
        ProcessedPayamakModel(
            1, payamak(1, "hello", Payamak.MESSAGE_TYPE_INBOX),
            Usability(PayamakUsabilityClass.Usable, UsabilityRate(0.8), emptyList())
        ), false
    )

    @Test
    fun `when similar conversations have messages, then the selection leaves those out`() {
        // Arrange
        val conversation = StoredConversation(ConversationId("989123456789", 98), setOf(1, 2), setOf(7, 8))

        // Act
        val (selection, args) = conversationSelection(conversation, linkedSetOf("+989123456789", "09123456789"))

        // Assert
        assertEquals("$CONVERSATION_TYPES_SELECTION AND (address = ? OR address = ?) AND _id NOT IN (7,8)", selection)
        assertEquals(listOf("+989123456789", "09123456789"), args.toList())
    }

    @Test
    fun `when a conversation has a reply, then the reply is shown while the category stays with the received message`() {
        // Arrange
        val reply = payamak(2, "on my way", Payamak.MESSAGE_TYPE_SENT)

        // Act
        val thread = threadOf(received, lastSent = reply)

        // Assert
        assertEquals("on my way", thread.newest.body)
        assertEquals(1L, thread.latestMessage.pp.id)
        assertTrue(thread.matchesSearch("my way"))
        assertTrue(thread.matchesSearch("HELLO"))
        assertFalse(thread.matchesSearch("other"))
    }

    @Test
    fun `when a conversation has no reply, then the received message is the newest`() {
        // Arrange
        val message = received

        // Act
        val thread = threadOf(message)

        // Assert
        assertEquals(1L, thread.newest.id)
    }
}
