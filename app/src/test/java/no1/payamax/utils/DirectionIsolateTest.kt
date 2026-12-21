package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectionIsolateTest {

    @Test
    fun `when the first letter is Latin, then the text is isolated left to right`() {
        // Arrange
        val label = "yeah!"

        // Act
        val result = label.isolatedByFirstLetter()

        // Assert
        assertEquals("\u2066yeah!\u2069", result)
    }

    @Test
    fun `when the first letter is Persian, then the text is isolated right to left`() {
        // Arrange
        val label = "ایرانسل ۱"

        // Act
        val result = label.isolatedByFirstLetter()

        // Assert
        assertEquals("\u2067ایرانسل ۱\u2069", result)
    }

    @Test
    fun `when the text starts with symbols or digits, then its first letter still decides`() {
        // Arrange
        val persian = "1. همراه اول"
        val latin = "!! ja! mobil"

        // Act
        val persianResult = persian.isolatedByFirstLetter()
        val latinResult = latin.isolatedByFirstLetter()

        // Assert
        assertEquals("\u2067$persian\u2069", persianResult)
        assertEquals("\u2066$latin\u2069", latinResult)
    }

    @Test
    fun `when the text has no letters, then it is isolated left to right`() {
        // Arrange
        val label = "123"

        // Act
        val result = label.isolatedByFirstLetter()

        // Assert
        assertEquals("\u2066123\u2069", result)
    }
}
