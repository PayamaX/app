package no1.payamax.modules.rankedorigin

import no1.payamax.contracts.PayamakUsabilityClass
import org.junit.Assert.assertEquals
import org.junit.Test

class UserRanksTest {

    @Test
    fun `when a category is stored as a rank, then the rank reads back as that category`() {
        // Arrange
        val categories = PayamakUsabilityClass.entries

        // Act
        val readBack = categories.map { categoryOfUserRank(it.userRank()) }

        // Assert
        assertEquals(categories, readBack)
    }

    @Test
    fun `when a rank is between categories, then the closest category is shown`() {
        // Arrange
        val ranks = listOf(0.95, 0.75, 0.4, 0.1)

        // Act
        val categories = ranks.map { categoryOfUserRank(it) }

        // Assert
        assertEquals(
            listOf(
                PayamakUsabilityClass.Important,
                PayamakUsabilityClass.Usable,
                PayamakUsabilityClass.Unknown,
                PayamakUsabilityClass.Spam,
            ),
            categories
        )
    }
}
