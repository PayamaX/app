package no1.payamax.utils

import no1.payamax.utils.ContactNameOrder.Script
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactNameOrderTest {

    private val order = ContactNameOrder(naturalOrder())

    @Test
    fun `when a letter is classified, then Persian letters, Arabic letters and others are told apart`() {
        // Arrange
        val persian = "آابپتثجچحخدذرزژسشصضطظعغفقکكگلمنوهیي"
        val arabic = "ةىأإؤئڤ"
        val other = "aZ1 +("

        // Act
        val persianScripts = persian.map { ContactNameOrder.scriptOf(it) }
        val arabicScripts = arabic.map { ContactNameOrder.scriptOf(it) }
        val otherScripts = other.map { ContactNameOrder.scriptOf(it) }

        // Assert
        assertEquals(List(persian.length) { Script.PERSIAN }, persianScripts)
        assertEquals(List(arabic.length) { Script.ARABIC }, arabicScripts)
        assertEquals(List(other.length) { Script.OTHER }, otherScripts)
    }

    @Test
    fun `when first letters are of different kinds, then Persian comes before Arabic and Arabic before others`() {
        // Arrange
        val names = listOf("Bob", "أحمد", "Ali", "یاسر", "123", "ڤيان", "زهرا")

        // Act
        val sorted = names.sortedWith(order)

        // Assert
        assertEquals(listOf("زهرا", "یاسر", "أحمد", "ڤيان", "123", "Ali", "Bob"), sorted)
    }

    @Test
    fun `when only the second letters differ in kind, then the same rule decides`() {
        // Arrange
        val latinFirst = listOf("aZ", "aة", "aب")
        val persianFirst = listOf("رa", "رة", "ری")

        // Act
        val sortedLatinFirst = latinFirst.sortedWith(order)
        val sortedPersianFirst = persianFirst.sortedWith(order)

        // Assert
        assertEquals(listOf("aب", "aة", "aZ"), sortedLatinFirst)
        assertEquals(listOf("ری", "رة", "رa"), sortedPersianFirst)
    }

    @Test
    fun `when later letters differ in kind, then the same rule decides`() {
        // Arrange
        val fatemeh = listOf("فاطمx", "فاطمة", "فاطمه")

        // Act
        val sorted = fatemeh.sortedWith(order)

        // Assert
        assertEquals(listOf("فاطمه", "فاطمة", "فاطمx"), sorted)
    }

    @Test
    fun `when the default order disagrees with the kind, then the kind wins`() {
        // Arrange: by code point Z (U+005A) is below ب (U+0628)
        val persian = "ب"
        val latin = "Z"

        // Act
        val persianVsLatin = order.compare(persian, latin)
        val latinVsPersian = order.compare(latin, persian)

        // Assert
        assertTrue(persianVsLatin < 0)
        assertTrue(latinVsPersian > 0)
    }

    @Test
    fun `when letters are of the same kind, then the default order decides`() {
        // Arrange
        val reversed = ContactNameOrder(reverseOrder())
        val persianNames = listOf("امید", "بهرام")
        val latinNames = listOf("Ali", "Bob")

        // Act
        val persianReversed = persianNames.sortedWith(reversed)
        val latinReversed = latinNames.sortedWith(reversed)
        val persianNatural = persianNames.reversed().sortedWith(order)

        // Assert
        assertEquals(listOf("بهرام", "امید"), persianReversed)
        assertEquals(listOf("Bob", "Ali"), latinReversed)
        assertEquals(listOf("امید", "بهرام"), persianNatural)
    }

    @Test
    fun `when one name starts the other, then the shorter one comes first`() {
        // Arrange
        val names = listOf("علیرضا", "علی")

        // Act
        val sorted = names.sortedWith(order)
        val sameName = order.compare("رضا", "رضا")

        // Assert
        assertEquals(listOf("علی", "علیرضا"), sorted)
        assertEquals(0, sameName)
    }
}
