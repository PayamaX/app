package no1.payamax.services

import android.content.ContextWrapper
import no1.payamax.TestMessages.fromContact
import no1.payamax.TestMessages.fromNumber
import no1.payamax.TestMessages.fromTitle
import no1.payamax.processors.CancelableUsabilityProcessor
import no1.payamax.processors.CodeUsabilityProcessor
import no1.payamax.processors.EmojiUsabilityProcessor
import no1.payamax.processors.LandlineOriginUsabilityProcessor
import no1.payamax.processors.OperatorOriginUsabilityProcessor
import no1.payamax.processors.PersonalOriginUsabilityProcessor
import no1.payamax.processors.PhonebookOriginUsabilityProcessor
import no1.payamax.processors.ThousandPrefixedOriginUsabilityProcessor
import no1.payamax.processors.TitledOriginUsabilityProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The rules that classify a message from its text or sender; null means the rule has no opinion. */
class UsabilityRulesTest {
    // The rules only use the context for their display names, which these tests don't read.
    private val context = ContextWrapper(null)

    @Test
    fun `when a line is like -code 1234-, then the message is important`() {
        // Arrange
        val rule = CodeUsabilityProcessor(context)
        val bodies = listOf("Your login\ncode: 48213", "OTP : 12345", "Your code is 48213", "")

        // Act
        val rates = bodies.map { rule.guess(fromTitle("BANK", it))?.probability }

        // Assert
        assertEquals(listOf(1.0, 1.0, null, null), rates)
    }

    @Test
    fun `when the last line unsubscribes with 11, then the message is advertising`() {
        // Arrange
        val rule = CancelableUsabilityProcessor(context)
        val advertising = listOf("حراج بزرگ\nلغو ۱۱", "Sale\nلغو 11", "Sale\nلغو١١")
        // Only the last line counts.
        val others = listOf("لغو 11\nSee you", "لغو سفارش")

        // Act
        val advertisingRates = advertising.map { rule.guess(fromTitle("SHOP", it))?.probability }
        val otherRates = others.map { rule.guess(fromTitle("SHOP", it))?.probability }

        // Assert
        assertEquals(listOf(0.1, 0.1, 0.1), advertisingRates)
        assertEquals(listOf(null, null), otherRates)
    }

    @Test
    fun `when a message has any emoji but a human face, then it is spam`() {
        // Arrange
        val rule = EmojiUsabilityProcessor(context)
        val bodies = listOf(
            "🔴 50% off", "Prize 1️⃣", "Love ❤️", "OK 👍", "🇮🇷", "⭐", "Cat 😺", "Robot 🤖", "Work 👨\u200D💻", "Hi 😊 🎁",
        )

        // Act
        val rates = bodies.associateWith { rule.guess(fromTitle("SHOP", it))?.probability }

        // Assert
        assertEquals(bodies.associateWith { 0.0 }, rates)
    }

    @Test
    fun `when a message has no emoji but human faces, then the emoji rule has no opinion`() {
        // Arrange
        val rule = EmojiUsabilityProcessor(context)
        val bodies = listOf(
            "See you 😊", "😂😂🤣", "☺️", "😮\u200D💨", "😶\u200D🌫️", "🙂\u200D↔️", "👩🏽", "👨🏻\u200D🦰", "🧔\u200D♂️",
            "سلام، کد ۱۲۳ # * 45", "© 2025 ✔", " ",
        )

        // Act
        val rates = bodies.associateWith { rule.guess(fromTitle("SHOP", it))?.probability }

        // Assert
        assertEquals(bodies.associateWith { null }, rates)
    }

    @Test
    fun `when a number starts with a thousand, then it is a bulk sender`() {
        // Arrange
        val rule = ThousandPrefixedOriginUsabilityProcessor(context)
        val prefixes = listOf("1000", "2000", "3000", "4000", "5000", "6000", "9000")

        // Act
        val bulkRates = prefixes.associateWith { rule.guess(fromNumber("${it}12345"))?.probability }
        val otherNumber = rule.guess(fromNumber("700012345"))
        val title = rule.guess(fromTitle("SHOP"))

        // Assert
        assertEquals(prefixes.associateWith { 0.0 }, bulkRates)
        assertNull(otherNumber)
        assertNull(title)
    }

    @Test
    fun `when a number is a short operator number, then it is a broadcast`() {
        // Arrange
        val rule = OperatorOriginUsabilityProcessor(context)
        val messages = listOf(fromNumber("700"), fromNumber("30001234"), fromNumber("09123456789"), fromTitle("IRANCELL"))

        // Act
        val rates = messages.map { rule.guess(it)?.probability }

        // Assert
        assertEquals(listOf(0.0, 0.0, null, null), rates)
    }

    @Test
    fun `when a number is a Tehran or Karaj landline, then it is not personal`() {
        // Arrange
        val rule = LandlineOriginUsabilityProcessor(context)
        val messages = listOf(fromNumber("02188776655"), fromNumber("02632221111"), fromNumber("03132221111"), fromTitle("BANK"))

        // Act
        val rates = messages.map { rule.guess(it)?.probability }

        // Assert
        assertEquals(listOf(0.0, 0.0, null, null), rates)
    }

    @Test
    fun `when a number is an Iranian mobile, then it is likely personal`() {
        // Arrange
        val rule = PersonalOriginUsabilityProcessor(context)
        val messages = listOf(fromNumber("09123456789"), fromNumber("+989123456789"), fromNumber("02188776655"), fromTitle("BANK"))

        // Act
        val rates = messages.map { rule.guess(it)?.probability }

        // Assert
        assertEquals(listOf(0.8, 0.8, null, null), rates)
    }

    @Test
    fun `when a sender has a title, then it is neutral`() {
        // Arrange
        val rule = TitledOriginUsabilityProcessor(context)

        // Act
        val title = rule.guess(fromTitle("BANK"))
        val number = rule.guess(fromNumber("09123456789"))

        // Assert
        assertEquals(0.5, title!!.probability, 0.0)
        assertNull(number)
    }

    @Test
    fun `when a sender is in the phonebook, then it is important`() {
        // Arrange
        val rule = PhonebookOriginUsabilityProcessor(context)

        // Act
        val contact = rule.guess(fromContact("Ali", "09123456789"))
        val stranger = rule.guess(fromNumber("09123456789"))

        // Assert
        assertEquals(1.0, contact!!.probability, 0.0)
        assertNull(stranger)
    }
}
