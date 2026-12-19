package no1.payamax.modules.payamak

import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability

/** What the local store knows about a batch of messages; see [PayamakStoreService.storedVerdicts]. */
data class StoredVerdicts(
    /** Valid verdicts by payamak id. */
    val verdicts: Map<Long, Usability>,
    /** Messages with no verdict yet, or with one computed under older rules. */
    val unprocessed: List<Payamak>,
) {
    fun countOf(categories: Collection<PayamakUsabilityClass>): Int =
        verdicts.values.count { it.clazz in categories }
}
