package no1.payamax

import androidx.compose.ui.text.style.TextDirection
import no1.payamax.composables.detectTextDirection
import no1.payamax.composables.withLineDirections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextDirectionDetectionTest {
    @Test
    fun `when text is Persian, then it is right to left`() {
        // Arrange
        val text = "کد تایید شما ۱۲۳۴ است"

        // Act
        val direction = detectTextDirection(text)

        // Assert
        assertEquals(TextDirection.Rtl, direction)
    }

    @Test
    fun `when text is English, then it is left to right`() {
        // Arrange
        val text = "Your code is 1234"

        // Act
        val direction = detectTextDirection(text)

        // Assert
        assertEquals(TextDirection.Ltr, direction)
    }

    @Test
    fun `when text mixes both directions, then the majority wins over the first letter`() {
        // Arrange
        val persianWithLatinStart = "MCI: بسته اینترنت شما فعال شد"
        val englishWithPersianStart = "سلام, your package has been activated"

        // Act
        val mostlyPersian = detectTextDirection(persianWithLatinStart)
        val mostlyEnglish = detectTextDirection(englishWithPersianStart)

        // Assert
        assertEquals(TextDirection.Rtl, mostlyPersian)
        assertEquals(TextDirection.Ltr, mostlyEnglish)
    }

    @Test
    fun `when text has several lines, then each line gets its own direction`() {
        // Arrange
        val mixedText = "Snapp\nMCI: کد تایید شما\n\n48213"
        val digitsText = "48213\n+98"

        // Act
        val mixed = withLineDirections(mixedText)
        val digitsOnly = withLineDirections(digitsText)

        // Assert
        assertEquals("\u200ESnapp\n\u200FMCI: کد تایید شما\n\n\u200F48213", mixed)
        assertEquals("48213\n+98", digitsOnly)
    }

    @Test
    fun `when text has only digits, then it has no direction`() {
        // Arrange
        val text = "+98 912 000 0000"

        // Act
        val direction = detectTextDirection(text)

        // Assert
        assertNull(direction)
    }
}
