package no1.payamax.modules.payamak

sealed interface SyncState {
	data object Idle : SyncState
	data class Running(val processed: Int, val total: Int) : SyncState
	data class Done(
		val total: Int,
		val classified: Int,
		val removed: Int,
		val durationMillis: Long,
		val finishedAt: Long,
	) : SyncState
}