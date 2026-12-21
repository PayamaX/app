package no1.payamax.model

import no1.payamax.TestMessages.fromContact
import no1.payamax.TestMessages.fromNumber
import no1.payamax.TestMessages.fromTitle
import no1.payamax.TestMessages.reviewable
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Grouping messages into conversations, and searching them. */
class PayamakThreadTest {
    @Test
    fun `all spellings of one number are one conversation`() {
        val key = threadKeyOf(fromNumber("09123456789"))
        assertEquals("num_9123456789", key)
        assertEquals(key, threadKeyOf(fromNumber("+989123456789")))
    }

    @Test
    fun `contacts and titles have their own keys`() {
        assertEquals("contact_7", threadKeyOf(fromContact("Ali", "09123456789")))
        assertEquals("title_bank", threadKeyOf(fromTitle(" BANK ")))
        assertEquals(threadKeyOf(fromTitle("bank")), threadKeyOf(fromTitle("Bank")))
    }

    @Test
    fun `the conversation address keeps the country code`() {
        assertEquals("+989123456789", fromNumber("+989123456789").origin.threadAddress())
        assertEquals("9123456789", fromNumber("09123456789").origin.threadAddress())
        assertEquals("BANK", fromTitle("BANK").origin.threadAddress())
    }

    private fun thread(payamak: Payamak, lastSent: Payamak? = null) = threadOf(reviewable(payamak), lastSent = lastSent)

    @Test
    fun `search finds the sender, the number and both last messages`() {
        val t = thread(fromNumber("+989123456789", "Your parcel arrived"), lastSent = fromNumber("+989123456789", "Thanks!", id = 2, type = Payamak.MESSAGE_TYPE_SENT))
        assertTrue(t.matchesSearch(""))
        assertTrue(t.matchesSearch("parcel"))
        assertTrue(t.matchesSearch("THANKS"))
        assertTrue(t.matchesSearch("912345"))
        assertFalse(t.matchesSearch("invoice"))
    }

    @Test
    fun `numbers typed in Persian or Arabic digits are found`() {
        val t = thread(fromNumber("09123456789", "hi"))
        assertTrue(t.matchesSearch("۹۱۲۳۴"))
        assertTrue(t.matchesSearch("٩١٢٣٤"))
    }

    @Test
    fun `when names or messages use Arabic or Persian ی and ک, then either spelling finds them`() {
        // Arrange
        val arabicName = thread(fromContact("علي كريمي", "09123456789", "سلام"))
        val persianText = thread(fromTitle("BANK", "کد یکبار مصرف"))

        // Act
        val nameByPersian = arabicName.matchesSearch("علی کریمی")
        val nameByArabic = arabicName.matchesSearch("علي كريمي")
        val textByArabic = persianText.matchesSearch("يكبار")

        // Assert
        assertTrue(nameByPersian)
        assertTrue(nameByArabic)
        assertTrue(textByArabic)
    }

    @Test
    fun `text in Persian digits is found as typed`() {
        val t = thread(fromTitle("BANK", "کد ۱۲۳۴"))
        assertTrue(t.matchesSearch("۱۲۳۴"))
    }

    @Test
    fun `the newest message is the reply if there is one`() {
        val received = fromNumber("09123456789", "hi", id = 1)
        val sent = fromNumber("09123456789", "yo", id = 2, type = Payamak.MESSAGE_TYPE_SENT)
        assertEquals(sent, thread(received, sent).newest)
        assertEquals(received, thread(received).newest)
    }

    @Test
    fun `deleting from a conversation`() {
        val received = fromNumber("09123456789", "hi", id = 1)
        val sent = fromNumber("09123456789", "yo", id = 2, type = Payamak.MESSAGE_TYPE_SENT)
        val conversation = Conversation(received, sent)
        assertNull(conversation.without { it == 1L })
        assertEquals(Conversation(received, null), conversation.without { it == 2L })
        assertEquals(conversation, conversation.without { false })
    }

    @Test
    fun `the category of a conversation follows its latest received message`() {
        val t = threadOf(reviewable(fromTitle("SHOP", "sale"), PayamakUsabilityClass.Spam))
        assertEquals(PayamakUsabilityClass.Spam, t.latestMessage.pp.activeUsabilityClass)
    }
}
