package no1.payamax.model

data class ReviewableProcessedPayamak(
    val pp: ProcessedPayamakModel,
    var selected: Boolean,
    val sendStatus: SmsSendStatus = SmsSendStatus.NONE
)