package no1.payamax.utils

import no1.payamax.contracts.countryCallingCodeOf

/** Keeps a grouped number on one line. */
private const val GROUP_SEPARATOR = ' '

private val phoneLike = Regex("""^\+?\d{6,}$""")


/** Whether [text] is a phone or service number that [formatPhoneForDisplay] groups, not a name. */
fun isPhoneNumber(text: String): Boolean = phoneLike.matches(text.trim())

/**
 * Formats a phone or service number for display only: digits are grouped and the country code is
 * put in parentheses, e.g. "+989123456789" → "(+98) 912 345 6789". Anything that is not a plain
 * number (sender names, short codes) is returned unchanged. Never use the result as a key.
 */
fun formatPhoneForDisplay(text: String): String {
    val trimmed = text.trim()
    if (!phoneLike.matches(trimmed)) return text

    if (trimmed.startsWith("+")) {
        val digits = trimmed.substring(1)
        val code = countryCallingCodeOf(digits) ?: return "+" + groupEvenly(digits)
        val national = digits.substring(code.length)
        val grouped = if (code == "98"/*TODO: remove hard coding*/) groupNational(national, international = true) else groupGeneric(national)
        return "(+$code)$GROUP_SEPARATOR$grouped"
    }
    return groupNational(trimmed, international = false)
}

private fun groupNational(digits: String, international: Boolean): String {
    val sizes = when {
        // Iranian mobile: 0912 345 6789 / 912 345 6789
        digits.length == 11 && digits.startsWith("09") -> listOf(4, 3, 4)
        digits.length == 10 && digits.startsWith("9") -> listOf(3, 3, 4)
        // Iranian landline: 021 1234 5678 / 21 1234 5678
        digits.length == 11 && digits.startsWith("0") -> listOf(3, 4, 4)
        // After +98 a 10-digit number is a landline with its area code (+98 21 1234 5678). Without
        // the country code it is more likely a service number, which is grouped evenly below.
        international && digits.length == 10 && digits[0] != '0' -> listOf(2, 4, 4)
        else -> return groupEvenly(digits)
    }
    return split(digits, sizes)
}

/**
 * National part of a foreign number: groups of three, with the last one or two groups of four
 * so no group is shorter than three ("170 123 4567", "151 1234 5678").
 */
private fun groupGeneric(digits: String): String {
    if (digits.length <= 4) return digits
    val fours = when (digits.length % 3) { 1 -> 1; 2 -> 2; else -> 0 }
    val threes = (digits.length - 4 * fours) / 3
    return split(digits, List(threes) { 3 } + List(fours) { 4 })
}

/** Service numbers and anything else: groups of four from the left, e.g. "3000 1234 56". */
private fun groupEvenly(digits: String): String = digits.chunked(4).joinToString(GROUP_SEPARATOR.toString())

private fun split(digits: String, sizes: List<Int>): String {
    val parts = mutableListOf<String>()
    var start = 0
    for (size in sizes) {
        parts += digits.substring(start, start + size)
        start += size
    }
    return parts.joinToString(GROUP_SEPARATOR.toString())
}
