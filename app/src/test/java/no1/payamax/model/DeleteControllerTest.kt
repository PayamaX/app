package no1.payamax.model

import kotlinx.coroutines.runBlocking
import no1.payamax.composables.DeleteController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Selecting and deleting messages or conversations. */
class DeleteControllerTest {
    private val controller = DeleteController<Long>()

    @Test
    fun `when a deletion succeeds, then delete mode is left`() = runBlocking {
        // Arrange
        controller.start(1)

        // Act
        controller.confirm()
        val wasConfirming = controller.isConfirming
        val deleted = controller.runDeletion { true }

        // Assert
        assertTrue(wasConfirming)
        assertTrue(deleted)
        assertFalse(controller.isActive)
        assertFalse(controller.isConfirming)
        assertFalse(controller.isDeleting)
    }

    @Test
    fun `when a deletion fails, then the selection is kept`() = runBlocking {
        // Arrange
        controller.start(1)
        controller.confirm()

        // Act
        val deleted = controller.runDeletion { false }

        // Assert
        assertFalse(deleted)
        assertTrue(controller.isActive)
        assertEquals(setOf(1L), controller.selectedKeys.keys)
        assertFalse(controller.isConfirming)
    }
}
