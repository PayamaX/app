package no1.payamax

import no1.payamax.composables.latinRuns
import org.junit.Assert.assertEquals
import org.junit.Test

class LatinRunsTest {
    private fun runs(text: String) = latinRuns(text).map { text.substring(it) }

    @Test
    fun `latin words and digits inside persian text are found with the spaces between them`() {
        assertEquals(listOf("Bank Melli", "12,500,000"), runs("بانک Bank Melli: مبلغ 12,500,000 ریال"))
    }

    @Test
    fun `codes and links are one run`() {
        assertEquals(listOf("482913"), runs("کد ورود: 482913"))
        assertEquals(listOf("https://x.ir/a?b=1"), runs("لینک https://x.ir/a?b=1 را باز کنید"))
    }

    @Test
    fun `edge punctuation stays with persian text`() {
        assertEquals(listOf("OTP"), runs("(OTP) کد"))
    }

    @Test
    fun `persian digits and persian-only text are left alone`() {
        assertEquals(emptyList<String>(), runs("مبلغ ۱۲۵۰۰ ریال"))
    }

    @Test
    fun `fully latin text is a single run up to its last letter`() {
        assertEquals(listOf("Your code is 1234. Do not share it"), runs("Your code is 1234. Do not share it."))
    }
}
