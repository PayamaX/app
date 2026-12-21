package no1.payamax.contracts

/** A message's type as stored in `PayamakEntity.type`, by name; [code] is the SMS provider's number. */
enum class PayamakType(val code: Int) {
    Inbox(Payamak.MESSAGE_TYPE_INBOX),
    Sent(Payamak.MESSAGE_TYPE_SENT),
    Draft(Payamak.MESSAGE_TYPE_DRAFT),
    Outbox(Payamak.MESSAGE_TYPE_OUTBOX),
    Failed(Payamak.MESSAGE_TYPE_FAILED),
    Queued(Payamak.MESSAGE_TYPE_QUEUED),

    /** Any other number the provider may use; it is kept in [code] only while not stored. */
    Other(-1);

    companion object {
        fun of(code: Int): PayamakType = entries.firstOrNull { it.code == code } ?: Other
    }
}
