package no1.payamax.modules.payamak

import kotlinx.coroutines.CompletableDeferred
import no1.payamax.utils.SimCard
import no1.payamax.db.PayamakEntity

sealed interface PayamakStoreWriteAction {
	data class Upsert(val entity: PayamakEntity) : PayamakStoreWriteAction
	data class UpdateRead(val id: Long, val read: Boolean) : PayamakStoreWriteAction
	data class UpdateSim(val id: Long, val sim: SimCard?) : PayamakStoreWriteAction
	data class UpdateStatus(val id: Long, val status: Int?) : PayamakStoreWriteAction
	data class Delete(val id: Long) : PayamakStoreWriteAction

	/** Writes nothing itself; numbers without a country code are matched after the writes before it. */
	data object ResolveNumbers : PayamakStoreWriteAction

	/** Writes nothing itself; completes [done] once the writes before it are in the database. */
	data class Flush(val done: CompletableDeferred<Unit>) : PayamakStoreWriteAction
}