package no1.payamax.modules.rankedorigin

import android.content.SharedPreferences
import androidx.core.content.edit
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.coroutines.asFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no1.payamax.BuildConfig
import no1.payamax.api.apis.RankedOriginsPublicV1ControllerApi
import no1.payamax.api.infrastructure.ClientException
import no1.payamax.api.models.RankedOriginPublicPortable
import no1.payamax.config.PaxConfig
import no1.payamax.config.PaxKeys.RANKED_ORIGIN_LAST_SYNCED
import no1.payamax.contracts.Origin
import no1.payamax.db.RankedOriginEntity
import no1.payamax.db.RankedOriginQueries
import no1.payamax.enums.OriginRankSource
import no1.payamax.hasValue
import no1.payamax.modules.auth.AccessTokens
import no1.payamax.modules.auth.HTTP_FORBIDDEN
import no1.payamax.modules.auth.HTTP_UNAUTHORIZED
import no1.payamax.modules.auth.SignInRequiredException
import no1.payamax.modules.auth.authorized
import no1.payamax.utils.InstantUtility.fromCompact
import no1.payamax.utils.Jinstant
import no1.payamax.utils.toCompact

class RankedOriginService(
    private val queries: RankedOriginQueries,
    private val preferences: SharedPreferences,
    private val accessTokens: AccessTokens,
    private val apiUrl: String = BuildConfig.PAX_API_URL,
) : RankedOriginContract {

    private val lastSyncedState by lazy { MutableStateFlow(loadLastSynced()) }

    override fun itemsFlow(): Flow<List<RankedOriginEntity>> = queries.list().asFlow().map { it.awaitAsList() }

    override suspend fun cachedItems(): List<RankedOriginPublicPortable> {
        return cachedEntries().map { it.portable() }
    }

    override suspend fun cachedEntries(): List<RankedOriginEntity> {
        return queries.list().awaitAsList()
    }

    override suspend fun upsert(origin: Origin, rank: Double, source: OriginRankSource) {
        mutex.withLock {
            val now = Jinstant.now().toEpochMilli()
            queries.upsert(
                origin.origin(),
                rank,
                source,
                0,
                now,
                null
            )
        }
    }

    override fun userItemsFlow(): Flow<List<RankedOriginEntity>> =
        queries.listBySource(OriginRankSource.User).asFlow().map { it.awaitAsList() }

    override fun countFlow(source: OriginRankSource): Flow<Long> =
        queries.countBySource(source).asFlow().map { it.awaitAsOne() }.flowOn(Dispatchers.IO)

    // The epoch stands for "never", so that the first sync asks for everything.
    override fun lastSyncedFlow(): Flow<Jinstant?> = lastSyncedState.map { instant -> instant.takeIf { it != Jinstant.EPOCH } }

    override suspend fun remove(id: Long) {
        mutex.withLock { queries.deleteById(id) }
    }

    override suspend fun sync() {
        val lastSynced = loadLastSynced()
        val lastSyncedText = lastSynced.toCompact()
        var cursorInstant: String? = null
        var cursorId: Long? = null
        do {
            val apiItems = try {
                fetchChanges(lastSyncedText, cursorInstant, cursorId)
            } catch (e: ClientException) {
                // Nobody is signed in, or they may not read this. A later sync asks again.
                if (e.statusCode == HTTP_UNAUTHORIZED || e.statusCode == HTTP_FORBIDDEN) return
                throw e
            }
            if (apiItems.isEmpty()) {
                break
            }
            sync(apiItems)

            cursorInstant = apiItems.last().updated
            cursorId = apiItems.last().identifier
        } while (true)

        persistLastSynced(Jinstant.now())
    }

    /** Without a session it asks without a token, which only an API that does not require one answers. */
    private suspend fun fetchChanges(
        lastSynced: String,
        cursorInstant: String?,
        cursorId: Long?,
    ): List<RankedOriginPublicPortable> = withContext(Dispatchers.IO) {
        val api = RankedOriginsPublicV1ControllerApi(apiUrl)
        fun fetch(token: String?): List<RankedOriginPublicPortable> {
            api.accessTokenProvider = { token }
            return api.getPublicRankedOriginChanges(
                lastSynced = lastSynced,
                client = PaxConfig.API_CLIENT,
                cursorInstant = cursorInstant,
                cursorIdentifier = cursorId,
            )
        }
        try {
            accessTokens.authorized { fetch(it) }
        } catch (_: SignInRequiredException) {
            fetch(null)
        }
    }

    private suspend fun sync(apiItems: List<RankedOriginPublicPortable>) {
        val now = Jinstant.now().toEpochMilli()
        for (item in apiItems) {
            val deleted = item.deleted?.let { fromCompact(it) }
            val apiGlobalId = item.globalId.toString()
            if (deleted.hasValue) {
                queries.delete(apiGlobalId)
            } else {
                queries.upsert(
                    item.origin!!,
                    item.rank!!.toDouble(),
                    OriginRankSource.PayamaX,
                    item.position!!.toLong(),
                    now,
                    apiGlobalId
                )
            }
        }
    }

    private fun refreshNeeded(): Boolean {
        val refreshNeeded = PaxConfig.RANKED_ORIGINS_AGE_MILLIS < Jinstant.now().toEpochMilli() - loadLastSynced().toEpochMilli()
        return refreshNeeded
    }

    private fun loadLastSynced(): Jinstant {
        val lastSyncedRaw = preferences.getString(RANKED_ORIGIN_LAST_SYNCED, "0.0")
        val lastSynced = fromCompact(lastSyncedRaw!!)
        return lastSynced
    }

    private fun persistLastSynced(value: Jinstant) {
        preferences.edit {
            putString(RANKED_ORIGIN_LAST_SYNCED, value.toCompact())
        }
        lastSyncedState.value = value
    }
}


private val mutex = Mutex()