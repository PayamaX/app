package no1.payamax.model

import no1.payamax.TestMessages.fromTitle
import no1.payamax.TestMessages.reviewable
import no1.payamax.contracts.PayamakUsabilityClass
import org.junit.Assert.assertEquals
import org.junit.Test

/** A user's correction of a category. */
class ProcessedPayamakTest {
    @Test
    fun `the user's expected category overrides the detected one`() {
        val pp = reviewable(fromTitle("SHOP"), PayamakUsabilityClass.Spam).pp
        assertEquals(PayamakUsabilityClass.Spam, pp.activeUsabilityClass)
        pp.expectedPayamakUsabilityClass = PayamakUsabilityClass.Important
        assertEquals(PayamakUsabilityClass.Important, pp.activeUsabilityClass)
    }
}
