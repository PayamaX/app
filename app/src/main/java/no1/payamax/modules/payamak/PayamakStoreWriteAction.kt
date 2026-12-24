package no1.payamax.modules.payamak

import no1.payamax.db.PayamakEntity

sealed interface PayamakStoreWriteAction {
	data class Upsert(val entity: PayamakEntity) : PayamakStoreWriteAction
	data class UpdateRead(val id: Long, val read: Boolean) : PayamakStoreWriteAction
	data class UpdateSim(val id: Long, val sim: StoredSim?) : PayamakStoreWriteAction
	data class Delete(val id: Long) : PayamakStoreWriteAction

	/** Writes nothing itself; numbers without a country code are matched after the writes before it. */
	data object ResolveNumbers : PayamakStoreWriteAction
}