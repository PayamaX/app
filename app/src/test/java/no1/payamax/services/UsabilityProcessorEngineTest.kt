package no1.payamax.services

import no1.payamax.TestMessages.fromTitle
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate
import org.junit.Assert.assertEquals
import org.junit.Test

/** How the rules' guesses are combined into a category. */
class UsabilityProcessorEngineTest {
    private fun rule(name: String, rate: Double?) = object : PayamakUsabilityRuleContract {
        override val name = name
        override fun guess(payamak: Payamak) = rate?.let { UsabilityRate(it) }
    }

    private fun classify(vararg rates: Double?) =
        UsabilityProcessorEngine(rates.mapIndexed { i, r -> rule("rule$i", r) }).detect(fromTitle("X", "hi"))

    @Test
    fun `the average of the rules with an opinion decides the category`() {
        assertEquals(PayamakUsabilityClass.Important, classify(1.0, 0.8).clazz)
        assertEquals(PayamakUsabilityClass.Usable, classify(0.8, null, 0.6).clazz)
        assertEquals(PayamakUsabilityClass.Unknown, classify(0.5).clazz)
        assertEquals(PayamakUsabilityClass.Spam, classify(0.0, 0.8).clazz)
        assertEquals(0.4, classify(0.0, 0.8).rate.probability, 1e-9)
    }

    @Test
    fun `category boundaries`() {
        assertEquals(PayamakUsabilityClass.Important, classify(0.9).clazz)
        assertEquals(PayamakUsabilityClass.Usable, classify(0.7).clazz)
        assertEquals(PayamakUsabilityClass.Unknown, classify(0.69).clazz)
        assertEquals(PayamakUsabilityClass.Spam, classify(0.49).clazz)
    }

    @Test
    fun `without any opinion a message is spam, and without rules unknown`() {
        assertEquals(PayamakUsabilityClass.Spam, classify(null, null).clazz)
        assertEquals(PayamakUsabilityClass.Unknown, UsabilityProcessorEngine(emptyList()).detect(fromTitle("X")).clazz)
    }

    @Test
    fun `every rule is listed in the results, with or without an opinion`() {
        val results = classify(1.0, null).processResults
        assertEquals(listOf("rule0", "rule1"), results.map { it.name })
        assertEquals(listOf(true, false), results.map { it.related })
        assertEquals(1.0, results[0].rate!!, 0.0)
    }
}
