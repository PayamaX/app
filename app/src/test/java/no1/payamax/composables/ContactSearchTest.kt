package no1.payamax.composables

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactSearchTest {

    private val number = "09123456789"

    @Test
    fun `when the name has Arabic letters and the query Persian ones, then the contact matches`() {
        // Arrange
        val name = "علي كريمي"
        val query = "علی کریمی"

        // Act
        val matches = contactMatches(name, number, query)

        // Assert
        assertTrue(matches)
    }

    @Test
    fun `when the name has Persian letters and the query Arabic ones, then the contact matches`() {
        // Arrange
        val name = "علی کریمی"
        val query = "علي كريمي"

        // Act
        val matches = contactMatches(name, number, query)

        // Assert
        assertTrue(matches)
    }

    @Test
    fun `when both use the same letters, then the contact matches`() {
        // Arrange
        val arabicName = "علي"
        val persianName = "علی"

        // Act
        val arabicMatches = contactMatches(arabicName, number, "علي")
        val persianMatches = contactMatches(persianName, number, "علی")

        // Assert
        assertTrue(arabicMatches)
        assertTrue(persianMatches)
    }

    @Test
    fun `when the name differs in more than ي or ك, then the contact does not match`() {
        // Arrange
        val name = "علی"
        val query = "عل ی"

        // Act
        val matches = contactMatches(name, number, query)

        // Assert
        assertFalse(matches)
    }

    @Test
    fun `when the number is typed in Persian digits, then the contact matches`() {
        // Arrange
        val query = "۹۱۲۳۴"

        // Act
        val matches = contactMatches("Ali", number, query)

        // Assert
        assertTrue(matches)
    }
}
