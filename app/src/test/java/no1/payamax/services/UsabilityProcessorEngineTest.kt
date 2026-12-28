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
    private fun rule(ruleKey: String, rate: Double?, name: Int = 0) = object : PayamakUsabilityRuleContract {
        override val key = ruleKey
        override val nameRes = name
        override fun guess(payamak: Payamak) = rate?.let { UsabilityRate(it) }
    }

    private fun classify(vararg rates: Double?) =
        UsabilityProcessorEngine(rates.mapIndexed { i, r -> rule("rule$i", r) }).detect(fromTitle("X", "hi"))

    @Test
    fun `when several rules have an opinion, then their average decides the category`() {
        // Arrange
        val importantRates = arrayOf(1.0, 0.8)
        val usableRates = arrayOf(0.8, null, 0.6)
        val unknownRates = arrayOf(0.5)
        val spamRates = arrayOf(0.0, 0.8)

        // Act
        val important = classify(*importantRates)
        val usable = classify(*usableRates)
        val unknown = classify(*unknownRates)
        val spam = classify(*spamRates)

        // Assert
        assertEquals(PayamakUsabilityClass.Important, important.clazz)
        assertEquals(PayamakUsabilityClass.Usable, usable.clazz)
        assertEquals(PayamakUsabilityClass.Unknown, unknown.clazz)
        assertEquals(PayamakUsabilityClass.Spam, spam.clazz)
        assertEquals(0.4, spam.rate.probability, 1e-9)
    }

    @Test
    fun `when a rate is at a category's boundary, then it belongs to the right category`() {
        // Arrange
        val rates = listOf(0.9, 0.7, 0.69, 0.49)

        // Act
        val classes = rates.map { classify(it).clazz }

        // Assert
        assertEquals(
            listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable, PayamakUsabilityClass.Unknown, PayamakUsabilityClass.Spam),
            classes
        )
    }

    @Test
    fun `when no rule has an opinion, then the message is spam, and without any rules unknown`() {
        // Arrange
        val engineWithoutRules = UsabilityProcessorEngine(emptyList())
        val message = fromTitle("X")

        // Act
        val withoutOpinion = classify(null, null)
        val withoutRules = engineWithoutRules.detect(message)

        // Assert
        assertEquals(PayamakUsabilityClass.Spam, withoutOpinion.clazz)
        assertEquals(PayamakUsabilityClass.Unknown, withoutRules.clazz)
    }

    @Test
    fun `when a message is classified, then every rule is in the results, with or without an opinion`() {
        // Arrange
        val rates = arrayOf(1.0, null)

        // Act
        val results = classify(*rates).processResults

        // Assert
        assertEquals(listOf("rule0", "rule1"), results.map { it.name })
        assertEquals(listOf(true, false), results.map { it.related })
        assertEquals(1.0, results[0].rate!!, 0.0)
    }

    @Test
    fun `when rules have names, then each is found by the key its results are stored with`() {
        // Arrange
        val engine = UsabilityProcessorEngine(listOf(rule("code", 1.0, name = 7), rule("emoji", null, name = 8)))

        // Act
        val names = engine.detect(fromTitle("X", "hi")).processResults.map { engine.ruleNames[it.name] }

        // Assert
        assertEquals(listOf(7, 8), names)
    }
}
