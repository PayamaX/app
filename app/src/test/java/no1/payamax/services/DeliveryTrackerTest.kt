package no1.payamax.services

import android.provider.Telephony
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryTrackerTest {

    private class MemoryStore : DeliveryStore {
        val values = HashMap<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String) { values[key] = value }
        override fun remove(key: String) { values.remove(key) }
        override fun keys(): Set<String> = values.keys.toSet()
    }

    private val store = MemoryStore()
    private var time = 1_000_000L
    private val tracker = DeliveryTracker(store) { time }

    @Test
    fun `when a sent message is stored, then it is pending delivery`() {
        // Arrange
        tracker.expect("a", parts = 1)

        // Act
        val status = tracker.stored("a", "content://sms/7")

        // Assert
        assertEquals(Telephony.Sms.STATUS_PENDING, status)
    }

    @Test
    fun `when its only part is delivered, then the message is delivered`() {
        // Arrange
        tracker.expect("a", parts = 1)
        tracker.stored("a", "content://sms/7")

        // Act
        val decided = tracker.report("a", DeliveryOutcome.DELIVERED)

        // Assert
        assertEquals("content://sms/7" to Telephony.Sms.STATUS_COMPLETE, decided)
        assertTrue("nothing left to follow", store.values.isEmpty())
    }

    @Test
    fun `when only some parts are delivered, then the message is not delivered yet`() {
        // Arrange
        tracker.expect("a", parts = 3)
        tracker.stored("a", "content://sms/7")

        // Act
        val afterTwo = listOf(tracker.report("a", DeliveryOutcome.DELIVERED), tracker.report("a", DeliveryOutcome.DELIVERED))
        val afterThree = tracker.report("a", DeliveryOutcome.DELIVERED)

        // Assert
        assertEquals(listOf(null, null), afterTwo)
        assertEquals("content://sms/7" to Telephony.Sms.STATUS_COMPLETE, afterThree)
    }

    @Test
    fun `when one part fails, then the message failed delivery`() {
        // Arrange
        tracker.expect("a", parts = 2)
        tracker.stored("a", "content://sms/7")

        // Act
        val decided = tracker.report("a", DeliveryOutcome.FAILED)

        // Assert
        assertEquals("content://sms/7" to Telephony.Sms.STATUS_FAILED, decided)
    }

    @Test
    fun `when the network is still trying, then nothing is decided`() {
        // Arrange
        tracker.expect("a", parts = 1)
        tracker.stored("a", "content://sms/7")

        // Act
        val decided = tracker.report("a", DeliveryOutcome.PENDING)

        // Assert
        assertNull(decided)
    }

    @Test
    fun `when the report comes before the message is stored, then storing it marks it delivered`() {
        // Arrange
        tracker.expect("a", parts = 1)
        val early = tracker.report("a", DeliveryOutcome.DELIVERED)

        // Act
        val status = tracker.stored("a", "content://sms/7")

        // Assert
        assertNull(early)
        assertEquals(Telephony.Sms.STATUS_COMPLETE, status)
        assertTrue(store.values.isEmpty())
    }

    @Test
    fun `when a report is for a message not followed, then it is ignored`() {
        // Arrange
        tracker.expect("a", parts = 1)
        tracker.forget("a")

        // Act
        val decided = tracker.report("a", DeliveryOutcome.DELIVERED)

        // Assert
        assertNull(decided)
        assertTrue(store.values.isEmpty())
    }

    @Test
    fun `when a message gets no report for a week, then it is no longer followed`() {
        // Arrange
        tracker.expect("old", parts = 1)
        tracker.stored("old", "content://sms/1")
        time += 8L * 24 * 60 * 60 * 1000

        // Act
        tracker.expect("new", parts = 1)

        // Assert
        assertTrue(store.values.keys.none { it.endsWith(":old") })
    }

    @Test
    fun `when a report's status is read, then it maps to delivered, pending or failed`() {
        // Arrange
        val statuses = listOf(0x00, 0x1F, 0x20, 0x3F, 0x40, 0x60)

        // Act
        val outcomes = statuses.map { deliveryOutcomeOf(it) }

        // Assert
        assertEquals(
            listOf(
                DeliveryOutcome.DELIVERED, DeliveryOutcome.DELIVERED,
                DeliveryOutcome.PENDING, DeliveryOutcome.PENDING,
                DeliveryOutcome.FAILED, DeliveryOutcome.FAILED,
            ),
            outcomes
        )
    }
}
