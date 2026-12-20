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
    fun `a long press starts delete mode with that item selected`() {
        controller.start(5)
        assertTrue(controller.isActive)
        assertEquals(setOf(5L), controller.selectedKeys.keys)
    }

    @Test
    fun `items are selected and unselected`() {
        controller.start()
        controller.setSelected(1, true)
        controller.setSelected(2, true)
        controller.setSelected(1, false)
        assertEquals(setOf(2L), controller.selectedKeys.keys)
        controller.selectOnly(listOf(3, 4))
        assertEquals(setOf(3L, 4L), controller.selectedKeys.keys)
    }

    @Test
    fun `stopping clears the selection`() {
        controller.start(1)
        controller.stop()
        assertFalse(controller.isActive)
        assertTrue(controller.selectedKeys.isEmpty())
    }

    @Test
    fun `a successful deletion leaves delete mode`() = runBlocking {
        controller.start(1)
        controller.confirm(deleteAll = false)
        assertTrue(controller.isConfirming)
        assertTrue(controller.runDeletion { true })
        assertFalse(controller.isActive)
        assertFalse(controller.isConfirming)
        assertFalse(controller.isDeleting)
    }

    @Test
    fun `a failed deletion keeps the selection`() = runBlocking {
        controller.start(1)
        controller.confirm(deleteAll = true)
        assertTrue(controller.deletesAll)
        assertFalse(controller.runDeletion { false })
        assertTrue(controller.isActive)
        assertEquals(setOf(1L), controller.selectedKeys.keys)
        assertFalse(controller.isConfirming)
    }
}
