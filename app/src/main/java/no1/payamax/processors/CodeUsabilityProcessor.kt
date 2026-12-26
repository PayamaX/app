package no1.payamax.processors

import no1.payamax.R
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate
import no1.payamax.utils.toEnglishDigits
import no1.payamax.utils.toPersianLetters

/** A verification code: the message has a word like "code" and a number of 4 to 8 digits, on any of its lines. */
class CodeUsabilityProcessor : PayamakUsabilityRuleContract {

	override val key = "code"
	override val nameRes = R.string.code

	override fun guess(payamak: Payamak): UsabilityRate? {
		var hasCodeWord = false
		var hasCodeNumber = false
		for (line in payamak.body.lines()) {
			for (word in wordsOf(line)) {
				if (!hasCodeWord && word in codeWords) hasCodeWord = true
				if (!hasCodeNumber && isCodeNumber(word)) hasCodeNumber = true
				if (hasCodeWord && hasCodeNumber) return UsabilityRate(1.0)
			}
		}
		return null
	}

	/**
	 * The words of [line] without the punctuation around them. "+49-221-79700744", "1,250,000" and
	 * links stay one word, so that their parts are not taken for a code.
	 */
	private fun wordsOf(line: String): List<String> = line.toEnglishDigits().toPersianLetters().lowercase()
		.split(' ', '\t', ':', '=', '-', ZERO_WIDTH_NON_JOINER)
		.map { word -> word.trim { !it.isLetterOrDigit() && it !in "+*#-/" } }

	private fun isCodeNumber(word: String): Boolean = word.length in 4..8 && word.all { it in '0'..'9' }

	private companion object {
		const val ZERO_WIDTH_NON_JOINER = '\u200C'

		/** In lower case, and compared with whole words: "کدام" is not "کد". */
		val codeWords = setOf(
			"code", "otp", "pin", "password", "passcode",
			"کد", "کدتایید", "رمز", "رمزپویا", "گذرواژه",
		)
	}
}
