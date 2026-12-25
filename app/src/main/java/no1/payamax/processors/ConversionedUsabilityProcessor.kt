package no1.payamax.processors

import android.content.Context
import no1.payamax.R
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate
import no1.payamax.db.PayamakEntityQueries

/** Someone the user has written to, as far as the stored messages tell. */
class ConversionalUsabilityProcessor(
    private val context: Context,
    private val queries: PayamakEntityQueries,
) : PayamakUsabilityRuleContract {
    override val name: String
        get() = context.getString(R.string.conversional)

    override fun guess(payamak: Payamak): UsabilityRate? {
        val cellNumber = payamak.origin.number ?: return null
        if (payamak.type == Payamak.MESSAGE_TYPE_SENT) return UsabilityRate(1.0)
        return if (queries.countSentTo("${cellNumber.main}").executeAsOne() > 0) UsabilityRate(1.0) else null
    }
}
