package no1.payamax.modules.payamak

import no1.payamax.db.PayamakEntity

sealed interface Write {
	data class Upsert(val entity: PayamakEntity) : Write
	data class UpdateRead(val id: Long, val read: Boolean) : Write
	data class UpdateSim(val id: Long, val sim: StoredSim?) : Write
	data class Delete(val id: Long) : Write
}