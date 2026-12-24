package no1.payamax.modules.payamak

/**
 * The SIM a message went through, as stored with it: Android's subscription [id], the SIM's [name]
 * (the one given in the phone's settings, else the operator), its [number] and its [operator], such as
 * Irancell, each null if Android did not tell.
 */
data class StoredSim(val id: Int, val name: String?, val number: String?, val operator: String?) {
    /** This SIM with what only [stored] knows of it, as Android tells nothing once it is out of the phone. */
    fun completedBy(stored: StoredSim?): StoredSim =
        if (stored?.id != id) this
        else StoredSim(id, name ?: stored.name, number ?: stored.number, operator ?: stored.operator)
}
