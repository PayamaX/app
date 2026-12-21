package no1.payamax.composables

import no1.payamax.cleanCompose.core.presentation.ui.theme.IncomingMessageFont
import no1.payamax.cleanCompose.core.presentation.ui.theme.OutgoingMessageFont
import org.junit.Assert.assertSame
import org.junit.Test

class MessageFontTest {

    @Test
    fun `when the message is incoming, then it uses the incoming font`() {
        // Arrange
        val isOutgoing = false

        // Act
        val font = messageFontOf(isOutgoing)

        // Assert
        assertSame(IncomingMessageFont, font)
    }

    @Test
    fun `when the message is outgoing, then it uses the outgoing font`() {
        // Arrange
        val isOutgoing = true

        // Act
        val font = messageFontOf(isOutgoing)

        // Assert
        assertSame(OutgoingMessageFont, font)
    }
}
