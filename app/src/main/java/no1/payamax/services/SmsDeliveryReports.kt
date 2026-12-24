package no1.payamax.services

/**
 * The outcome of a status report's TP-Status (3GPP TS 23.040): 0x00–0x1F the message reached the
 * recipient, 0x20–0x3F the network is still trying, anything else it gave up.
 */
fun deliveryOutcomeOf(tpStatus: Int): DeliveryOutcome = when (tpStatus) {
    in 0x00..0x1F -> DeliveryOutcome.DELIVERED
    in 0x20..0x3F -> DeliveryOutcome.PENDING
    else -> DeliveryOutcome.FAILED
}

