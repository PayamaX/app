package no1.payamax.services

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceivingSimTest {

    private val slots = mapOf(0 to 2, 1 to 4)

    @Test
    fun `when the intent names the subscription, then that subscription is used`() {
        // Arrange
        val extras = mapOf("android.telephony.extra.SUBSCRIPTION_INDEX" to 2, "android.telephony.extra.SLOT_INDEX" to 1)

        // Act
        val subId = subscriptionIdFrom({ extras[it] }, { slots[it] ?: -1 })

        // Assert
        assertEquals(2, subId)
    }

    @Test
    fun `when the intent uses the older subscription name, then that subscription is used`() {
        // Arrange
        val extras = mapOf("subscription" to 2)

        // Act
        val subId = subscriptionIdFrom({ extras[it] }, { slots[it] ?: -1 })

        // Assert
        assertEquals(2, subId)
    }

    @Test
    fun `when the intent names only the slot, then the subscription in that slot is used`() {
        // Arrange
        val extras = mapOf("slot" to 0)

        // Act
        val subId = subscriptionIdFrom({ extras[it] }, { slots[it] ?: -1 })

        // Assert
        assertEquals(2, subId)
    }

    @Test
    fun `when the intent names no SIM, then it is unknown`() {
        // Arrange
        val extras = emptyMap<String, Int>()

        // Act
        val subId = subscriptionIdFrom({ extras[it] }, { slots[it] ?: -1 })

        // Assert
        assertEquals(-1, subId)
    }

    @Test
    fun `when the subscription extra is invalid, then the slot is used instead`() {
        // Arrange
        val extras = mapOf("android.telephony.extra.SUBSCRIPTION_INDEX" to -1, "android.telephony.extra.SLOT_INDEX" to 1)

        // Act
        val subId = subscriptionIdFrom({ extras[it] }, { slots[it] ?: -1 })

        // Assert
        assertEquals(4, subId)
    }
}
