package no1.payamax.model

import no1.payamax.contracts.Payamak

/**
 * The SIM to send a new message of a conversation through: the one its last message went through,
 * sent or received. Messages whose SIM is unknown or no longer [isUsable] are skipped;
 * [Payamak.NO_SIM] (the phone's default SIM) if none is left.
 */
fun defaultSendingSim(newestFirst: List<Payamak>, isUsable: (subId: Int) -> Boolean): Int =
    newestFirst.firstOrNull { it.subId >= 0 && isUsable(it.subId) }?.subId ?: Payamak.NO_SIM
