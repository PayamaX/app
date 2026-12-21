package no1.payamax.model

import no1.payamax.contracts.Payamak
import no1.payamax.utils.toQueryable

/** Tells whether a message's body contains the searched text. */
fun interface BodyMatcher {
    fun matches(payamak: Payamak): Boolean

    companion object {
        /** Compares bodies in memory, normalized like the stored `queryable` text. */
        fun inMemory(query: String): BodyMatcher {
            val normalized = query.toQueryable()
            return BodyMatcher { it.body.toQueryable().contains(normalized, ignoreCase = true) }
        }
    }
}
