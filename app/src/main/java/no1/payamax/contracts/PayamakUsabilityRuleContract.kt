package no1.payamax.contracts

import androidx.annotation.StringRes

interface PayamakUsabilityRuleContract {
    /** Names the rule in stored results and reports, so it must never change. */
    val key: String

    /** The rule's name to show. Not to be stored: resource ids differ from build to build. */
    @get:StringRes
    val nameRes: Int

    fun guess(payamak: Payamak): UsabilityRate?
}
