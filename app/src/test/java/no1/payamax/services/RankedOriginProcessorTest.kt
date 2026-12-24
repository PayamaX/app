package no1.payamax.services

import android.content.ContextWrapper
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import no1.payamax.TestMessages.fromNumber
import no1.payamax.TestMessages.fromTitle
import no1.payamax.api.models.RankedOriginPublicPortable
import no1.payamax.contracts.Origin
import no1.payamax.db.RankedOriginEntity
import no1.payamax.enums.OriginRankSource
import no1.payamax.modules.rankedorigin.RankedOriginContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ranks of senders, from PayamaX's shared list and from the user's own corrections. */
class RankedOriginProcessorTest {
    private var entries = listOf<RankedOriginEntity>()

    private val provider = object : RankedOriginContract {
        // The background load and ensureLoaded() see the same list, so their order doesn't matter.
        override fun itemsFlow() = flow { emit(entries) }
        override suspend fun cachedItems() = emptyList<RankedOriginPublicPortable>()
        override suspend fun cachedEntries() = entries
        override suspend fun sync() {}
        override suspend fun upsert(origin: Origin, rank: Double, source: OriginRankSource) {}
        override fun userItemsFlow() = flow { emit(entries.filter { it.source == OriginRankSource.User }) }
        override suspend fun remove(id: Long) {}
    }

    private fun entry(origin: String, rank: Double, source: OriginRankSource, synced: Long = 0) =
        RankedOriginEntity(0, origin, rank, source, 0, synced, null)

    private fun processor(vararg list: RankedOriginEntity): RankedOriginProcessor {
        entries = list.toList()
        return RankedOriginProcessor(provider, ContextWrapper(null)).also { runBlocking { it.ensureLoaded() } }
    }

    @Test
    fun `when a title is ranked, then it matches ignoring case`() {
        // Arrange
        val p = processor(entry("Bank", 0.9, OriginRankSource.PayamaX))

        // Act
        val sameTitle = p.guess(fromTitle("BANK"))
        val otherTitle = p.guess(fromTitle("SHOP"))

        // Assert
        assertEquals(0.9, sameTitle!!.probability, 0.0)
        assertNull(otherTitle)
    }

    @Test
    fun `when a number is ranked with a country code, then it matches by its ending`() {
        // Arrange
        val p = processor(entry("+989123456789", 0.2, OriginRankSource.PayamaX))

        // Act
        val rate = p.guess(fromNumber("09123456789"))

        // Assert
        assertEquals(0.2, rate!!.probability, 0.0)
    }

    @Test
    fun `when the user corrected a sender, then their latest correction wins over shared ranks`() {
        // Arrange
        val p = processor(
            entry("bank", 0.0, OriginRankSource.PayamaX),
            entry("BANK", 0.3, OriginRankSource.User, synced = 1),
            entry("Bank", 1.0, OriginRankSource.User, synced = 2),
        )

        // Act
        val rate = p.guess(fromTitle("bank"))
        val overridden = p.hasUserOverride(fromTitle("bank"))

        // Assert
        assertEquals(1.0, rate!!.probability, 0.0)
        assertTrue(overridden)
    }

    @Test
    fun `when a sender has several shared ranks, then they are averaged`() {
        // Arrange
        val p = processor(entry("shop", 0.2, OriginRankSource.PayamaX), entry("SHOP", 0.6, OriginRankSource.PayamaX))

        // Act
        val rate = p.guess(fromTitle("shop"))
        val overridden = p.hasUserOverride(fromTitle("shop"))

        // Assert
        assertEquals(0.4, rate!!.probability, 1e-9)
        assertFalse(overridden)
    }

    @Test
    fun `when the ranks change, then the fingerprint changes`() {
        // Arrange
        val p = processor(entry("shop", 0.2, OriginRankSource.PayamaX))
        val before = p.rulesFingerprint

        // Act
        entries = listOf(entry("shop", 0.3, OriginRankSource.User))
        runBlocking { p.ensureLoaded() }

        // Assert
        assertNotNull(before)
        assertNotEquals(before, p.rulesFingerprint)
    }
}
