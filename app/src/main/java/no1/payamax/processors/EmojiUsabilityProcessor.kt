package no1.payamax.processors

import android.content.Context
import no1.payamax.R
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.contracts.UsabilityRate

/** People chat with face emojis; any other emoji marks the message as spam. */
class EmojiUsabilityProcessor(private val context: Context) : PayamakUsabilityRuleContract {
    override val name: String
        get() = context.getString(R.string.emoji)

    override fun guess(payamak: Payamak): UsabilityRate? {
        if (payamak.body.isBlank()) return null
        val withoutFaces = payamak.body.replace(humanFaceRegex, " ")
        return if (emojiRegex.containsMatchIn(withoutFaces)) UsabilityRate(0.0) else null
    }

    private companion object {
        /** Animals, monsters, devils, skulls, robots and the like are not human, so they are left out. */
        val humanFaces = listOf(
            // Smiling and affectionate
            "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂", "🙂", "🙃", "🫠", "😉", "😊", "😇",
            "🥰", "😍", "🤩", "😘", "😗", "☺", "😚", "😙", "🥲",
            // Tongue, hands and thinking
            "😋", "😛", "😜", "🤪", "😝", "🤑", "🤗", "🤭", "🫢", "🫣", "🤫", "🤔", "🫡",
            // Neutral and skeptical
            "🤐", "🤨", "😐", "😑", "😶", "🫥", "😶\u200D🌫", "😏", "😒", "🙄", "😬", "😮\u200D💨", "🤥", "🫨",
            "🙂\u200D↔", "🙂\u200D↕",
            // Sleepy and unwell
            "😌", "😔", "😪", "🤤", "😴", "🫩", "😷", "🤒", "🤕", "🤢", "🤮", "🤧", "🥵", "🥶", "🥴", "😵",
            "😵\u200D💫", "🤯",
            // Hats, glasses and costumes
            "🤠", "🥳", "🥸", "😎", "🤓", "🧐", "🤡",
            // Concerned
            "😕", "🫤", "😟", "🙁", "☹", "😮", "😯", "😲", "😳", "🫪", "🥺", "🥹", "😦", "😧", "😨", "😰", "😥",
            "😢", "😭", "😱", "😖", "😣", "😞", "😓", "😩", "😫", "🥱",
            // Angry
            "😤", "😡", "😠", "🤬",
            // People
            "👶", "🧒", "👦", "👧", "🧑", "👱", "👨", "🧔", "👩", "🧓", "👴", "👵", "👲", "👳", "🧕",
        )

        /** A face with its optional skin tone, hair style or gender, and variation selector. */
        val humanFaceRegex = Regex(
            // Longest first, so that a joined face is not cut at its first part.
            humanFaces.sortedByDescending { it.length }.joinToString("|", "(?:", ")") +
                """[\x{1F3FB}-\x{1F3FF}]?(?:\u200D[\x{1F9B0}-\x{1F9B3}\u2640\u2642])?\uFE0F?"""
        )

        /**
         * Written out because the regex engines of Android and the JVM name the emoji property differently.
         * Symbols that are plain text by default, like ✔ and ©, only count when U+FE0F makes them emojis.
         */
        val emojiRegex = Regex(
            listOf(
                // Keycaps, like 1️⃣
                """[0-9#*]\uFE0F?\u20E3""",
                // Text symbols shown as emojis, like ❤️
                """[\u00A9\u00AE\u203C-\u3299\x{1F000}-\x{1FAFF}]\uFE0F""",
                // Always emojis, in the basic plane
                """[\u231A\u231B\u23E9-\u23EC\u23F0\u23F3\u25FD\u25FE\u2614\u2615\u2648-\u2653\u267F\u2693\u26A1""" +
                    """\u26AA\u26AB\u26BD\u26BE\u26C4\u26C5\u26CE\u26D4\u26EA\u26F2\u26F3\u26F5\u26FA\u26FD\u2705""" +
                    """\u270A\u270B\u2728\u274C\u274E\u2753-\u2755\u2757\u2795-\u2797\u27B0\u27BF\u2B1B\u2B1C\u2B50\u2B55]""",
                // Always emojis, in the supplementary planes; 1F1E6-1F1FF are the flag letters
                """[\x{1F004}\x{1F0CF}\x{1F18E}\x{1F191}-\x{1F19A}\x{1F1E6}-\x{1F1FF}\x{1F201}\x{1F21A}\x{1F22F}""" +
                    """\x{1F232}-\x{1F236}\x{1F238}-\x{1F23A}\x{1F250}\x{1F251}\x{1F300}-\x{1F64F}\x{1F680}-\x{1F6FF}""" +
                    """\x{1F7E0}-\x{1F7EB}\x{1F7F0}\x{1F90C}-\x{1F9FF}\x{1FA70}-\x{1FAFF}]""",
            ).joinToString("|")
        )
    }
}
