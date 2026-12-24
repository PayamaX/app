package no1.payamax.model

import no1.payamax.modules.payamak.StoredSim

data class ReviewableProcessedPayamak(
    val pp: ProcessedPayamakModel,
    var selected: Boolean,
    val sendStatus: SmsSendStatus = SmsSendStatus.NONE,
    /** The SIM the message went through, as stored with it. */
    val sim: StoredSim? = null,
)