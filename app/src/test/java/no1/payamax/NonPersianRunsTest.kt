package no1.payamax

import no1.payamax.composables.nonPersianRuns
import org.junit.Assert.assertEquals
import org.junit.Test

class NonPersianRunsTest {
    private fun runs(text: String) = nonPersianRuns(text).map { text.substring(it) }

    @Test
    fun `when Persian text has Latin words and digits, then they are found with the spaces between them`() {
        // Arrange
        val text = "بانک Bank Melli: مبلغ 12,500,000 ریال"

        // Act
        val found = runs(text)

        // Assert
        assertEquals(listOf("Bank Melli", "12,500,000"), found)
    }

    @Test
    fun `when Persian text has a code or a link, then each is one run`() {
        // Arrange
        val code = "کد ورود: 482913"
        val link = "لینک https://x.ir/a?b=1 را باز کنید"

        // Act
        val found = runs(code) + runs(link)

        // Assert
        assertEquals(listOf("482913", "https://x.ir/a?b=1"), found)
    }

    @Test
    fun `when punctuation is at the edge of a run, then it stays with the Persian text`() {
        // Arrange
        val text = "(OTP) کد"

        // Act
        val found = runs(text)

        // Assert
        assertEquals(listOf("OTP"), found)
    }

    @Test
    fun `when text is fully Latin, then it is a single run up to its last letter`() {
        // Arrange
        val text = "Your code is 1234. Do not share it."

        // Act
        val found = runs(text)

        // Assert
        assertEquals(listOf("Your code is 1234. Do not share it"), found)
    }

    @Test
    fun `when text has only Arabic-script letters and digits, then there are no runs`() {
        // Arrange: Persian, Arabic, Kurdish and Urdu; both kinds of digits; a stretched word; a vowel mark.
        val texts = listOf("مبلغ ۱۲۵۰۰ ریال", "علي كريم ٣٤", "ڕۆژ", "ٹھیک", "ســلام", "سَلام")

        // Act
        val found = texts.flatMap { runs(it) }

        // Assert
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun `when Persian text has words of other scripts, then they are found like Latin ones`() {
        // Arrange: Russian, Greek with Chinese, Hindi, Hebrew, and a letter outside the 16-bit range.
        val hebrew = "\u05E9\u05DC\u05D5\u05DD"
        val rareChinese = "\uD842\uDFB7"
        val texts = listOf("سلام Привет мир خوبی", "متن Γειά 你好 متن", "متن हिन्दी، متن", "$hebrew سلام", "متن $rareChinese متن")

        // Act
        val found = texts.flatMap { runs(it) }

        // Assert
        assertEquals(listOf("Привет мир", "Γειά 你好", "हिन्दी", hebrew, rareChinese), found)
    }

    @Test
    fun `when a character has combining marks, then they stay in its run`() {
        // Arrange: the keycap emoji of 1, and an e followed by a separate accent.
        val keycap = "1\uFE0F\u20E3"
        val accented = "Jose\u0301"

        // Act
        val found = runs("کد $keycap است") + runs("نام $accented است")

        // Assert
        assertEquals(listOf(keycap, accented), found)
    }

    @Test
    fun `when text has emoji, then they only belong to a run between NonPersian words`() {
        // Arrange
        val texts = listOf("سلام 😀👍🏽 خوبی", "Hi 😀 متن", "Hi 😀 you متن")

        // Act
        val found = texts.map { runs(it) }

        // Assert
        assertEquals(listOf(emptyList(), listOf("Hi"), listOf("Hi 😀 you")), found)
    }

    @Test
    fun `when text is empty or only punctuation, then there are no runs`() {
        // Arrange
        val texts = listOf("", " .,")

        // Act
        val found = texts.flatMap { runs(it) }

        // Assert
        assertEquals(emptyList<String>(), found)
    }
}
