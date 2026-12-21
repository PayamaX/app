package no1.payamax

import no1.payamax.composables.avatarInitial
import no1.payamax.contracts.CellNumber
import no1.payamax.contracts.Contact
import no1.payamax.contracts.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvatarInitialTest {
    @Test
    fun `when the sender is a number outside the phonebook, then it gets the default avatar`() {
        // Arrange
        val origins = listOf(
            Origin(CellNumber(98, 9123456789), null, null),
            Origin(CellNumber(null, 7575), null, null),
            Origin(null, "+98*1", null),
            Origin(null, "", null),
        )

        // Act
        val initials = origins.map { it.avatarInitial() }

        // Assert
        initials.forEach { assertNull(it) }
    }

    @Test
    fun `when the sender is a contact, then it gets the default avatar`() {
        // Arrange
        val contact = Origin(CellNumber(98, 9123456789), null, Contact(7, "Ali"))

        // Act
        val initial = contact.avatarInitial()

        // Assert
        assertNull(initial)
    }

    @Test
    fun `when the sender has a title, then it keeps its first letter`() {
        // Arrange
        val snapp = Origin(null, "Snapp", null)
        val hamrahAval = Origin(null, "همراه اول", null)

        // Act
        val initials = listOf(snapp, hamrahAval).map { it.avatarInitial() }

        // Assert
        assertEquals(listOf("S", "ه"), initials)
    }
}
