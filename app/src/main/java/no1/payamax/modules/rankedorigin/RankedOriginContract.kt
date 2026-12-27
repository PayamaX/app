package no1.payamax.modules.rankedorigin

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.coroutines.asFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import no1.payamax.api.models.RankedOriginPublicPortable
import no1.payamax.contracts.Origin
import no1.payamax.db.RankedOriginEntity
import no1.payamax.enums.OriginRankSource
import no1.payamax.utils.Jinstant

interface RankedOriginContract {
    fun itemsFlow(): Flow<List<RankedOriginEntity>>
    suspend fun cachedItems(): List<RankedOriginPublicPortable>
    suspend fun cachedEntries(): List<RankedOriginEntity>
    suspend fun sync()
    suspend fun upsert(origin: Origin, rank: Double, source: OriginRankSource)

    /** The senders the user ranked themselves, newest first. */
    fun userItemsFlow(): Flow<List<RankedOriginEntity>>

    /** How many senders are ranked by [source]. */
    fun countFlow(source: OriginRankSource): Flow<Long>

    /** When the rankings were last updated from the server, or null if they never were. */
    fun lastSyncedFlow(): Flow<Jinstant?>

    /** Removes the ranked sender with [id]. */
    suspend fun remove(id: Long)
}