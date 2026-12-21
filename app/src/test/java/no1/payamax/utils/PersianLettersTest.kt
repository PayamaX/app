package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class PersianLettersTest {

    @Test
    fun `when text has Arabic ي or ك, then they become Persian ی and ک`() {
        // Arrange
        val text = "علي كريمي"

        // Act
        val result = text.toPersianLetters()

        // Assert
        assertEquals("علی کریمی", result)
    }

    @Test
    fun `when text has no Arabic ي or ك, then it is unchanged`() {
        // Arrange
        val text = "علی کریمی Ali ة ى ۱۲"

        // Act
        val result = text.toPersianLetters()

        // Assert
        assertEquals(text, result)
    }

    @Test
    fun `when text is made queryable, then ي and ك become Persian and ZWNJ becomes a space`() {
        // Arrange
        val text = "علي كريمي می\u200Cخواهد"

        // Act
        val result = text.toQueryable()

        // Assert
        assertEquals("علی کریمی می خواهد", result)
    }
}
