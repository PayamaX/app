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
    fun `titles are matched ignoring case`() {
        val p = processor(entry("Bank", 0.9, OriginRankSource.PayamaX))
        assertEquals(0.9, p.guess(fromTitle("BANK"))!!.probability, 0.0)
        assertNull(p.guess(fromTitle("SHOP")))
    }

    @Test
    fun `numbers are matched by their ending, whatever prefix is stored`() {
        val p = processor(entry("+989123456789", 0.2, OriginRankSource.PayamaX))
        assertEquals(0.2, p.guess(fromNumber("09123456789"))!!.probability, 0.0)
    }

    @Test
    fun `the user's latest correction wins over shared ranks`() {
        val p = processor(
            entry("bank", 0.0, OriginRankSource.PayamaX),
            entry("BANK", 0.3, OriginRankSource.User, synced = 1),
            entry("Bank", 1.0, OriginRankSource.User, synced = 2),
        )
        assertEquals(1.0, p.guess(fromTitle("bank"))!!.probability, 0.0)
        assertTrue(p.hasUserOverride(fromTitle("bank")))
    }

    @Test
    fun `shared ranks are averaged`() {
        val p = processor(entry("shop", 0.2, OriginRankSource.PayamaX), entry("SHOP", 0.6, OriginRankSource.PayamaX))
        assertEquals(0.4, p.guess(fromTitle("shop"))!!.probability, 1e-9)
        assertFalse(p.hasUserOverride(fromTitle("shop")))
    }

    @Test
    fun `the fingerprint changes with the ranks`() {
        val p = processor(entry("shop", 0.2, OriginRankSource.PayamaX))
        val before = p.rulesFingerprint
        assertNotNull(before)
        entries = listOf(entry("shop", 0.3, OriginRankSource.User))
        runBlocking { p.ensureLoaded() }
        assertNotEquals(before, p.rulesFingerprint)
    }
}
