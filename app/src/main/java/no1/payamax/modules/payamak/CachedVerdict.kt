package no1.payamax.modules.payamak

import no1.payamax.contracts.Payamak
import no1.payamax.contracts.Usability

data class CachedVerdict(
    val originKey: String,
    val received: Long,
    val type: Int,
    val bodyHash: Int,
    val read: Boolean,
    val usability: Usability,
    val fingerprint: String,
    /** The SIM the message went through, as stored. */
    val sim: StoredSim? = null,
) {
	fun matches(payamak: Payamak): Boolean =
		received == payamak.received &&
			type == payamak.type &&
			bodyHash == payamak.body.hashCode() &&
			originKey == payamak.originKey()
}