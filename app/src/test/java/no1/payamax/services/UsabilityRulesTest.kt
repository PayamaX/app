package no1.payamax.services

import android.content.ContextWrapper
import no1.payamax.TestMessages.fromContact
import no1.payamax.TestMessages.fromNumber
import no1.payamax.TestMessages.fromTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The rules that classify a message from its text or sender; null means the rule has no opinion. */
class UsabilityRulesTest {
    // The rules only use the context for their display names, which these tests don't read.
    private val context = ContextWrapper(null)

    @Test
    fun `a line like "code 1234" marks a message important`() {
        val rule = CodeUsabilityProcessor(context)
        assertEquals(1.0, rule.guess(fromTitle("BANK", "Your login\ncode: 48213"))!!.probability, 0.0)
        assertEquals(1.0, rule.guess(fromTitle("BANK", "OTP : 12345"))!!.probability, 0.0)
        assertNull(rule.guess(fromTitle("BANK", "Your code is 48213")))
        assertNull(rule.guess(fromTitle("BANK", "")))
    }

    @Test
    fun `an unsubscribe line ending with 11 marks a message as advertising`() {
        val rule = CancelableUsabilityProcessor(context)
        assertEquals(0.1, rule.guess(fromTitle("SHOP", "حراج بزرگ\nلغو ۱۱"))!!.probability, 0.0)
        assertEquals(0.1, rule.guess(fromTitle("SHOP", "Sale\nلغو 11"))!!.probability, 0.0)
        assertEquals(0.1, rule.guess(fromTitle("SHOP", "Sale\nلغو١١"))!!.probability, 0.0)
        // Only the last line counts.
        assertNull(rule.guess(fromTitle("SHOP", "لغو 11\nSee you")))
        assertNull(rule.guess(fromTitle("SHOP", "لغو سفارش")))
    }

    @Test
    fun `decorative emojis mark a message as spam`() {
        val rule = EmojiUsabilityProcessor(context)
        assertEquals(0.0, rule.guess(fromTitle("SHOP", "🔴 50% off"))!!.probability, 0.0)
        assertEquals(0.0, rule.guess(fromTitle("SHOP", "Prize 1️⃣"))!!.probability, 0.0)
        assertNull(rule.guess(fromTitle("FRIEND", "See you 😊")))
        assertNull(rule.guess(fromTitle("FRIEND", " ")))
    }

    @Test
    fun `bulk sender numbers starting with a thousand are advertising`() {
        val rule = ThousandPrefixedOriginUsabilityProcessor(context)
        for (prefix in listOf("1000", "2000", "3000", "4000", "5000", "6000", "9000")) {
            assertEquals(prefix, 0.0, rule.guess(fromNumber("${prefix}12345"))!!.probability, 0.0)
        }
        assertNull(rule.guess(fromNumber("700012345")))
        assertNull(rule.guess(fromTitle("SHOP")))
    }

    @Test
    fun `short operator numbers are broadcasts`() {
        val rule = OperatorOriginUsabilityProcessor(context)
        assertEquals(0.0, rule.guess(fromNumber("700"))!!.probability, 0.0)
        assertEquals(0.0, rule.guess(fromNumber("30001234"))!!.probability, 0.0)
        assertNull(rule.guess(fromNumber("09123456789")))
        assertNull(rule.guess(fromTitle("IRANCELL")))
    }

    @Test
    fun `Tehran and Karaj landlines are not personal`() {
        val rule = LandlineOriginUsabilityProcessor(context)
        assertEquals(0.0, rule.guess(fromNumber("02188776655"))!!.probability, 0.0)
        assertEquals(0.0, rule.guess(fromNumber("02632221111"))!!.probability, 0.0)
        assertNull(rule.guess(fromNumber("03132221111")))
        assertNull(rule.guess(fromTitle("BANK")))
    }

    @Test
    fun `Iranian mobile numbers are likely personal`() {
        val rule = PersonalOriginUsabilityProcessor(context)
        assertEquals(0.8, rule.guess(fromNumber("09123456789"))!!.probability, 0.0)
        assertEquals(0.8, rule.guess(fromNumber("+989123456789"))!!.probability, 0.0)
        assertNull(rule.guess(fromNumber("02188776655")))
        assertNull(rule.guess(fromTitle("BANK")))
    }

    @Test
    fun `senders with a title are neutral`() {
        val rule = TitledOriginUsabilityProcessor(context)
        assertEquals(0.5, rule.guess(fromTitle("BANK"))!!.probability, 0.0)
        assertNull(rule.guess(fromNumber("09123456789")))
    }

    @Test
    fun `senders in the phonebook are important`() {
        val rule = PhonebookOriginUsabilityProcessor(context)
        assertEquals(1.0, rule.guess(fromContact("Ali", "09123456789"))!!.probability, 0.0)
        assertNull(rule.guess(fromNumber("09123456789")))
    }
}
