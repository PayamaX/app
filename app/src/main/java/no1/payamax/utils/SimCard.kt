package no1.payamax.utils

/** A SIM in the phone: its slot (0 for SIM 1) and carrier. */
data class SimCard(val slotIndex: Int, val carrier: String?)