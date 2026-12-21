package no1.payamax.composables

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThirdPartyLibrariesTest {

    @Test
    fun `when listing third-party libraries, then both bundled fonts are credited`() {
        // Arrange
        val expected = listOf("Vazirmatn", "Dastkhat")

        // Act
        val names = thirdPartyLibraries.map { it.name }

        // Assert
        assertEquals(expected, names)
    }

    @Test
    fun `when listing third-party libraries, then each has an author, a license and a web link`() {
        // Arrange
        val libraries = thirdPartyLibraries

        // Act
        val incomplete = libraries.filter {
            it.authors.isBlank() || it.license.isBlank() || !it.url.startsWith("https://")
        }

        // Assert
        assertTrue("incomplete: $incomplete", incomplete.isEmpty())
    }
}
