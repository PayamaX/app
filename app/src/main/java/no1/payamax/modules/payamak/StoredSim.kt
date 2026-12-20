package no1.payamax.modules.payamak

/**
 * The SIM a message went through, as stored with it: Android's subscription [id], the SIM's [name]
 * (the one given in the phone's settings, else the carrier) and its [number], each null if Android
 * did not tell.
 */
data class StoredSim(val id: Int, val name: String?, val number: String?)
