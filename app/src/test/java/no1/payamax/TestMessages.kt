package no1.payamax

import no1.payamax.contracts.Contact
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.contracts.cellNumberOrNull
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak

/** Builders shared by the tests: messages from a number, a sender title or a contact. */
object TestMessages {
    fun fromNumber(address: String, body: String = "", id: Long = 1, received: Long = id, type: Int = Payamak.MESSAGE_TYPE_INBOX) =
        Payamak(id, received, Origin(address.cellNumberOrNull(), null, null), body, type)

    fun fromTitle(title: String, body: String = "", id: Long = 1, received: Long = id) =
        Payamak(id, received, Origin(null, title, null), body)

    fun fromContact(name: String, address: String, body: String = "", id: Long = 1, contactId: Long = 7) =
        Payamak(id, id, Origin(address.cellNumberOrNull(), null, Contact(contactId, name)), body)

    fun reviewable(payamak: Payamak, clazz: PayamakUsabilityClass = PayamakUsabilityClass.Usable) =
        ReviewableProcessedPayamak(
            ProcessedPayamakModel(payamak.id, payamak, Usability(clazz, UsabilityRate(0.8), emptyList())),
            selected = false
        )
}
