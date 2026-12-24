package no1.payamax.utils

import java.text.Collator

/**
 * Compares contact names letter by letter. At each position a Persian letter comes before an
 * Arabic one, and an Arabic one before anything else. Two letters of the same kind are compared
 * with [defaultOrder]. The first position that differs decides; a name that is the start of the
 * other comes first.
 */
class ContactNameOrder(
    private val defaultOrder: Comparator<in String> = Collator.getInstance()
) : Comparator<String> {

    enum class Script { PERSIAN, ARABIC, OTHER }

    override fun compare(a: String, b: String): Int {
        for (i in 0 until minOf(a.length, b.length)) {
            val x = a[i]
            val y = b[i]
            if (x == y) continue
            val byScript = scriptOf(x).compareTo(scriptOf(y))
            if (byScript != 0) return byScript
            val byDefault = defaultOrder.compare(x.toString(), y.toString())
            if (byDefault != 0) return byDefault
        }
        return a.length - b.length
    }

    companion object {
        /** The 32 letters of the Persian alphabet, with آ and the Arabic ك and ي. */
        private const val PERSIAN_LETTERS = "آابپتثجچحخدذرزژسشصضطظعغفقکكگلمنوهیي"

        fun scriptOf(c: Char): Script = when {
            c in PERSIAN_LETTERS -> Script.PERSIAN
            isArabicScript(c) -> Script.ARABIC
            else -> Script.OTHER
        }

        private fun isArabicScript(c: Char): Boolean =
            c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\u08A0'..'\u08FF' ||
                c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'
    }
}
