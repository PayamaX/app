package no1.payamax

import androidx.compose.ui.text.style.TextDirection
import no1.payamax.composables.detectTextDirection
import no1.payamax.composables.withLineDirections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextDirectionDetectionTest {
    @Test
    fun persianTextIsRtl() {
        assertEquals(TextDirection.Rtl, detectTextDirection("کد تایید شما ۱۲۳۴ است"))
    }

    @Test
    fun englishTextIsLtr() {
        assertEquals(TextDirection.Ltr, detectTextDirection("Your code is 1234"))
    }

    @Test
    fun majorityWinsOverFirstStrongCharacter() {
        assertEquals(TextDirection.Rtl, detectTextDirection("MCI: بسته اینترنت شما فعال شد"))
        assertEquals(TextDirection.Ltr, detectTextDirection("سلام, your package has been activated"))
    }

    @Test
    fun eachLineGetsItsOwnDirection() {
        assertEquals(
            "\u200ESnapp\n\u200FMCI: کد تایید شما\n\n\u200F48213",
            withLineDirections("Snapp\nMCI: کد تایید شما\n\n48213")
        )
        assertEquals("48213\n+98", withLineDirections("48213\n+98"))
    }

    @Test
    fun digitsOnlyHaveNoDirection() {
        assertNull(detectTextDirection("+98 912 000 0000"))
    }
}
