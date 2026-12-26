package no1.payamax.processors

import no1.payamax.R
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate
import no1.payamax.hasValue

class TitledOriginUsabilityProcessor : PayamakUsabilityRuleContract {
    override val key = "titled"
    override val nameRes = R.string.titled

    override fun guess(payamak: Payamak): UsabilityRate? {
        return if (payamak.origin.title.hasValue) UsabilityRate(1.0) else null
    }
}