package no1.payamax

import no1.payamax.composables.UNKNOWN_SENDER_INITIAL
import no1.payamax.composables.avatarInitial
import no1.payamax.contracts.CellNumber
import no1.payamax.contracts.Origin
import org.junit.Assert.assertEquals
import org.junit.Test

class AvatarInitialTest {
    @Test
    fun `numbers outside the phonebook get the unknown sender mark`() {
        assertEquals(UNKNOWN_SENDER_INITIAL, Origin(CellNumber(98, 9123456789), null, null).avatarInitial())
        assertEquals(UNKNOWN_SENDER_INITIAL, Origin(CellNumber(null, 7575), null, null).avatarInitial())
        assertEquals(UNKNOWN_SENDER_INITIAL, Origin(null, "+98*1", null).avatarInitial())
        assertEquals(UNKNOWN_SENDER_INITIAL, Origin(null, "", null).avatarInitial())
    }

    @Test
    fun `titled senders keep their first letter`() {
        assertEquals("S", Origin(null, "Snapp", null).avatarInitial())
        assertEquals("ه", Origin(null, "همراه اول", null).avatarInitial())
    }
}
