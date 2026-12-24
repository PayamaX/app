package no1.payamax.model

import no1.payamax.TestMessages.fromContact
import no1.payamax.TestMessages.fromNumber
import no1.payamax.TestMessages.fromTitle
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PayamaksFilterTest {

    private fun processed(payamak: Payamak, clazz: PayamakUsabilityClass = PayamakUsabilityClass.Usable) =
        ProcessedPayamakModel(payamak.id, payamak, Usability(clazz, UsabilityRate(0.8), emptyList()))

    private fun sent(address: String, body: String, id: Long, received: Long) =
        fromNumber(address, body, id = id, received = received, type = Payamak.MESSAGE_TYPE_SENT)

    private val usable = PayamaksFilter(types = listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable))

    @Test
    fun `when a reply is newer than the received message, then it is the conversation's last message`() {
        // Arrange
        val received = processed(fromNumber("09123456789", "hi", id = 1, received = 1000))
        val reply = processed(sent("09123456789", "hello", id = 2, received = 2000))

        // Act
        val conversations = conversationsOf(listOf(received, reply))

        // Assert
        val conversation = conversations.single()
        assertEquals(2L, conversation.lastPayamak.pp.id)
    }

    @Test
    fun `when the sent message is older, then the received one is the conversation's last message`() {
        // Arrange
        val earlier = processed(sent("09123456789", "hello", id = 1, received = 1000))
        val received = processed(fromNumber("09123456789", "hi", id = 2, received = 2000))

        // Act
        val conversation = conversationsOf(listOf(earlier, received)).single()

        // Assert
        assertEquals(2L, conversation.lastPayamak.pp.id)
    }

    @Test
    fun `when nothing was received, then the sent message is the conversation's last message`() {
        // Arrange
        val only = processed(sent("09123456789", "hello", id = 1, received = 1000))

        // Act
        val conversation = conversationsOf(listOf(only)).single()

        // Assert
        assertEquals(1L, conversation.lastPayamak.pp.id)
    }

    @Test
    fun `when a contact has two numbers, then each number is its own conversation`() {
        // Arrange
        val home = processed(fromContact("Ali", "02188776655", "from home", id = 1, contactId = 7))
        val mobile = processed(fromContact("Ali", "09123456789", "from mobile", id = 2, contactId = 7))

        // Act
        val conversations = conversationsOf(listOf(home, mobile))

        // Assert
        assertEquals(listOf(2L, 1L), conversations.map { it.lastPayamak.pp.id })
        assertEquals(listOf("9123456789", "2188776655"), conversations.map { it.key })
    }

    @Test
    fun `when there are several conversations, then the newest comes first`() {
        // Arrange
        val bank = processed(fromTitle("BANK", "code", id = 1, received = 1000))
        val shop = processed(fromTitle("SHOP", "sale", id = 2, received = 3000))
        val friend = processed(fromNumber("09123456789", "hi", id = 3, received = 2000))

        // Act
        val conversations = conversationsOf(listOf(bank, shop, friend))

        // Assert
        assertEquals(listOf(2L, 3L, 1L), conversations.map { it.lastPayamak.pp.id })
    }

    @Test
    fun `when the category is not in the filter's types, then the conversation is not accepted`() {
        // Arrange
        val spam = conversationsOf(listOf(processed(fromTitle("SPAM", "buy"), PayamakUsabilityClass.Spam))).single()
        val bank = conversationsOf(listOf(processed(fromTitle("BANK", "code")))).single()

        // Act
        val spamAccepted = usable.accepts(spam, emptySet())
        val bankAccepted = usable.accepts(bank, emptySet())

        // Assert
        assertFalse(spamAccepted)
        assertTrue(bankAccepted)
    }

    @Test
    fun `when the originator query is set, then names and numbers in any digits or letters match`() {
        // Arrange
        val ali = conversationsOf(listOf(processed(fromContact("علي كريمي", "09123456789", "hi")))).single()
        val byName = usable.copy(incomingPayamakOriginatorQuery = "علی کریمی")
        val byPersianDigits = usable.copy(incomingPayamakOriginatorQuery = "۹۱۲۳۴")
        val byOther = usable.copy(incomingPayamakOriginatorQuery = "رضا")

        // Act
        val results = listOf(byName, byPersianDigits, byOther).map { it.accepts(ali, emptySet()) }

        // Assert
        assertEquals(listOf(true, true, false), results)
    }

    @Test
    fun `when a number is searched with its country code, then it matches with and without a plus`() {
        // Arrange
        val conversation = conversationsOf(listOf(processed(fromNumber("+989123456789", "hi")))).single()

        // Act
        val results = listOf("+98912", "98912", "+49").map { conversation.originatorMatches(it) }

        // Assert
        assertEquals(listOf(true, true, false), results)
    }

    @Test
    fun `when the body query is set, then only conversations with a matching message are accepted`() {
        // Arrange
        val conversation = conversationsOf(
            listOf(
                processed(fromNumber("09123456789", "hi", id = 1, received = 1000)),
                processed(sent("09123456789", "hello", id = 2, received = 2000)),
            )
        ).single()
        val filter = usable.copy(bodyQuery = "hello")

        // Act
        val matched = filter.accepts(conversation, setOf(conversation.key))
        val otherMatched = filter.accepts(conversation, setOf("989121111111"))

        // Assert
        assertTrue(matched)
        assertFalse(otherMatched)
    }

    @Test
    fun `when the originator and body queries are both set, then a match of either is enough`() {
        // Arrange
        val conversation = conversationsOf(listOf(processed(fromTitle("BANK", "code", id = 1)))).single()
        val bySender = usable.copy(bodyQuery = "bank", incomingPayamakOriginatorQuery = "bank")
        val byBody = usable.copy(bodyQuery = "code", incomingPayamakOriginatorQuery = "code")
        val otherCategory = bySender.copy(types = listOf(PayamakUsabilityClass.Spam))

        // Act
        val results = listOf(
            bySender.accepts(conversation, emptySet()),
            byBody.accepts(conversation, setOf(conversation.key)),
            byBody.accepts(conversation, emptySet()),
            otherCategory.accepts(conversation, setOf(conversation.key)),
        )

        // Assert
        assertEquals(listOf(true, true, false, false), results)
    }

    @Test
    fun `when unsupported filters are set, then they are ignored`() {
        // Arrange
        val conversation = conversationsOf(listOf(processed(fromTitle("BANK", "code")))).single()
        val filter = usable.copy(
            incomingPayamakOriginatorContact = true,
            outcomingSimLabel = "Irancell",
            outcomingSimNumber = "+989121111111",
            outcomingSimId = "2",
        )

        // Act
        val accepted = filter.accepts(conversation, emptySet())

        // Assert
        assertTrue(accepted)
    }
}
