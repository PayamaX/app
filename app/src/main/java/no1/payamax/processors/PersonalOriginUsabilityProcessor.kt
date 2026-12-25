package no1.payamax.processors

import android.content.Context
import no1.payamax.R
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate

class PersonalOriginUsabilityProcessor(private val context: Context) : PayamakUsabilityRuleContract {
    override val name: String
        get() = context.getString(R.string.mobile)

    override fun guess(payamak: Payamak): UsabilityRate? {
        if (payamak.origin.number == null)
            return null
        val textual = payamak.origin.number.main.toString()
        val matches: Boolean = textual.matches(cellPattern)
		return if (matches) {
			if (textual.startsWith("999") || textual.startsWith("998"))
				UsabilityRate(0.0)
			else
				UsabilityRate(0.8)
		} else null
    }

    val cellPattern = Regex("9\\d{9}")
}
