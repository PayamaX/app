package no1.payamax.contracts

import no1.payamax.hasValue
import kotlin.math.log10
import kotlin.math.pow

data class CellNumber(val prefix: Int?, val main: Long) {
    fun dump(indent: String): String {
        val output = StringBuffer("\n")
        output.append("${indent}prefix: $prefix\n")
        output.append("${indent}main: $main\n")
        return output.toString()
    }

    fun displayable(): String {
        var output = ""
        if (prefix.hasValue)
            output += "+$prefix";
        output += main;
        return output;
    }
}

private val prefixes = listOf(98)

fun Long.cellNumber(): CellNumber {
    val fullLength = log10(this.toDouble()).toInt() + 1
    for (prefix in prefixes) {
        val prefixLength = log10(prefix.toDouble()).toInt() + 1
        val c = 10.0.pow((fullLength - prefixLength).toDouble())
        val divided = (this / c).toInt()
        if (divided == prefix) {
            val plainNumber = this % c
            return CellNumber(prefix, plainNumber.toLong())
        }
    }
    return CellNumber(null, this)
}
/** ITU-T E.164 two-digit country calling codes; other codes start with 1 or 7 (one digit) or are three digits. */
private val twoDigitCountryCodes = setOf(
    20, 27, 30, 31, 32, 33, 34, 36, 39, 40, 41, 43, 44, 45, 46, 47, 48, 49,
    51, 52, 53, 54, 55, 56, 57, 58, 60, 61, 62, 63, 64, 65, 66,
    81, 82, 84, 86, 90, 91, 92, 93, 94, 95, 98,
)

/**
 * The country calling code at the start of an international number written without "+", e.g.
 * "49" for "491701234567". Calling codes are prefix-free, so the first match is the code.
 */
fun countryCallingCodeOf(internationalDigits: String): String? {
    if (internationalDigits.length < 4 || !internationalDigits.all { it in '0'..'9' }) return null
    val first = internationalDigits[0]
    return when {
        first == '0' -> null
        first == '1' || first == '7' -> internationalDigits.substring(0, 1)
        internationalDigits.substring(0, 2).toInt() in twoDigitCountryCodes -> internationalDigits.substring(0, 2)
        else -> internationalDigits.substring(0, 3)
    }
}

/**
 * Parses an SMS address into a [CellNumber]. An address in international form ("+49…" or
 * "0049…") keeps its country code whatever the country; anything else is parsed as before
 * (only Iran's 98 is recognised without a "+"). Returns null for non-numeric senders.
 */
fun String.cellNumberOrNull(): CellNumber? {
    val trimmed = trim()
    val international = when {
        trimmed.startsWith("+") -> trimmed.substring(1)
        trimmed.startsWith("00") -> trimmed.substring(2)
        else -> null
    }
    if (international != null) {
        val code = countryCallingCodeOf(international)
        val national = code?.let { international.substring(it.length).toLongOrNull() }
        if (code != null && national != null && national > 0) return CellNumber(code.toInt(), national)
    }
    return trimmed.toLongOrNull()?.cellNumber()
}
