package no1.payamax

import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.threadOf
import no1.payamax.utils.commonAddressSpellings
import no1.payamax.utils.subscriberDigitsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `all spellings of a number share their subscriber digits`() {
        for (address in listOf("09123456789", "+989123456789", "0912 345 6789", "(0912) 345-6789")) {
            assertEquals(address, "9123456789", subscriberDigitsOf(address))
        }
    }

    @Test
    fun `short codes and titles have no subscriber digits`() {
        assertNull(subscriberDigitsOf("7575"))
        assertNull(subscriberDigitsOf("Shop 09123456789"))
        assertEquals(setOf("Snapp"), commonAddressSpellings("Snapp"))
        assertTrue(commonAddressSpellings("").isEmpty())
    }

    @Test
    fun `a reply is shown while the category stays with the received message`() {
        val thread = threadOf(received, lastSent = payamak(2, "on my way", Payamak.MESSAGE_TYPE_SENT))
        assertEquals("on my way", thread.newest.body)
        assertEquals(1L, thread.latestMessage.pp.id)
        assertTrue(thread.matchesSearch("my way"))
        assertTrue(thread.matchesSearch("HELLO"))
        assertFalse(thread.matchesSearch("other"))
    }

    @Test
    fun `without a reply the received message is the newest`() {
        assertEquals(1L, threadOf(received).newest.id)
    }
}
