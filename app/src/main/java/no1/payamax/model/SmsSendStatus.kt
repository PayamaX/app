package no1.payamax.model

import no1.payamax.contracts.Payamak

enum class SmsSendStatus {
    NONE,
    SENDING,
    SENT,
    /** Sent, and the network reported that it reached the recipient. */
    DELIVERED,
    FAILED
}

/** Telephony.Sms.STATUS_COMPLETE: the message's delivery report said it arrived. */
private const val DELIVERY_STATUS_COMPLETE = 0

/** The send status of a stored message of SMS [type] with delivery [status] (Telephony.Sms.STATUS_*), if known. */
fun sendStatusOf(type: Int, status: Int?): SmsSendStatus = when (type) {
    Payamak.MESSAGE_TYPE_SENT -> if (status == DELIVERY_STATUS_COMPLETE) SmsSendStatus.DELIVERED else SmsSendStatus.SENT
    Payamak.MESSAGE_TYPE_OUTBOX, Payamak.MESSAGE_TYPE_QUEUED -> SmsSendStatus.SENDING
    Payamak.MESSAGE_TYPE_FAILED -> SmsSendStatus.FAILED
    else -> SmsSendStatus.NONE
}
