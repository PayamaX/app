package no1.payamax.modules.rankedorigin

import no1.payamax.contracts.PayamakUsabilityClass

/** The rank stored when the user puts a sender in [this] category. */
fun PayamakUsabilityClass.userRank(): Double = when (this) {
    PayamakUsabilityClass.Important -> 1.0
    PayamakUsabilityClass.Usable -> 0.8
    PayamakUsabilityClass.Unknown -> 0.5
    PayamakUsabilityClass.Spam -> 0.0
}

/** The category a user's [rank] stands for: the one whose [userRank] is closest. */
fun categoryOfUserRank(rank: Double): PayamakUsabilityClass =
    PayamakUsabilityClass.entries.minBy { kotlin.math.abs(it.userRank() - rank) }
