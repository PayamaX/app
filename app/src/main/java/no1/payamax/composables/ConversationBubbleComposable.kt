package no1.payamax.composables

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import no1.payamax.R
import no1.payamax.cleanCompose.core.presentation.ui.theme.ColorSchemeExtension
import no1.payamax.cleanCompose.core.presentation.ui.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.model.SmsSendStatus
import androidx.compose.ui.graphics.luminance
import no1.payamax.cleanCompose.core.presentation.ui.theme.IncomingBubbleDark
import no1.payamax.cleanCompose.core.presentation.ui.theme.IncomingBubbleLight
import no1.payamax.cleanCompose.core.presentation.ui.theme.OnIncomingBubbleDark
import no1.payamax.cleanCompose.core.presentation.ui.theme.OnIncomingBubbleLight
import no1.payamax.cleanCompose.core.presentation.ui.theme.OnOutgoingBubbleDark
import no1.payamax.cleanCompose.core.presentation.ui.theme.OnOutgoingBubbleLight
import no1.payamax.cleanCompose.core.presentation.ui.theme.OutgoingBubbleDark
import no1.payamax.cleanCompose.core.presentation.ui.theme.OutgoingBubbleLight
import no1.payamax.utils.CalendarType
import no1.payamax.utils.toFormattedDateString
import no1.payamax.utils.toFormattedTimeString

@Composable
fun ConversationBubbleComposable(
    message: ReviewableProcessedPayamak,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    calendarType: CalendarType,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The SIM the message went through, shown opposite its time; nothing if null. */
    simLabel: String? = null,
) {
    val isOutgoing = message.pp.payamak.isOutgoing
    val spacing = MaterialTheme.spacing
    val usabilityClass = message.pp.activeUsabilityClass
    val (_, _, strokeColor) = ColorSchemeExtension.getUsabilityColors(usabilityClass)

    val bubbleShape = if (isOutgoing) {
        AbsoluteRoundedCornerShape(topLeft = 18.dp, topRight = 18.dp, bottomLeft = 18.dp, bottomRight = 4.dp)
    } else {
        AbsoluteRoundedCornerShape(topLeft = 18.dp, topRight = 18.dp, bottomLeft = 4.dp, bottomRight = 18.dp)
    }

    // Blue bubbles, in shades that suit the light or dark theme in use.
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val containerColor = when {
        isSelectionMode && isSelected -> MaterialTheme.colorScheme.surfaceVariant
        isOutgoing -> if (dark) OutgoingBubbleDark else OutgoingBubbleLight
        else -> if (dark) IncomingBubbleDark else IncomingBubbleLight
    }

    val textColor = when {
        isSelectionMode && isSelected -> MaterialTheme.colorScheme.onSurface
        isOutgoing -> if (dark) OnOutgoingBubbleDark else OnOutgoingBubbleLight
        else -> if (dark) OnIncomingBubbleDark else OnIncomingBubbleLight
    }

    val bubbleAlignment = if (isOutgoing) AbsoluteAlignment.Right else AbsoluteAlignment.Left

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.medium, vertical = 3.dp),
        horizontalAlignment = bubbleAlignment
    ) {
        Surface(
            shape = bubbleShape,
            color = containerColor,
            tonalElevation = if (isOutgoing) 1.dp else 2.dp,
            border = if (isSelectionMode && isSelected) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.error)
            } else if (!isOutgoing && usabilityClass == PayamakUsabilityClass.Spam) {
                BorderStroke(1.dp, strokeColor.copy(alpha = 0.5f))
            } else {
                null
            },
            modifier = Modifier
                .widthIn(min = 60.dp, max = 320.dp)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            Column(
                // As wide as its widest child, so that the body can fill it.
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .width(IntrinsicSize.Max)
            ) {
                if (!isOutgoing && usabilityClass == PayamakUsabilityClass.Spam) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = strokeColor.copy(alpha = 0.15f),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = getUsabilityPersianTitle(usabilityClass),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = strokeColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                DirectionalText(
                    text = message.pp.payamak.body,
                    // Lines of both directions reach their own edge of the bubble.
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    fontFamily = messageFontOf(isOutgoing),
                    color = textColor
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = if (simLabel != null) Modifier.fillMaxWidth() else Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (simLabel != null) {
                        Text(
                            text = simLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = textColor.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            // Takes the room the time leaves, so the time stays at the far side.
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                    }
                    val language = currentAppLanguage()
                    Text(
                        text = "${message.pp.payamak.received.toFormattedDateString(calendarType, language)}  ${message.pp.payamak.received.toFormattedTimeString(language)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = textColor.copy(alpha = 0.7f)
                    )

                    if (isOutgoing) {
                        when (message.sendStatus) {
                            SmsSendStatus.FAILED -> {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = stringResource(R.string.sms_failed),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .combinedClickable(onClick = onRetryClick)
                                )
                            }
                            SmsSendStatus.NONE -> Unit
                            else -> {
                                // The bubble's own text color: the theme color would vanish on blue.
                                Text(
                                    text = stringResource(sendStatusLabel(message.sendStatus)),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = if (message.sendStatus == SmsSendStatus.DELIVERED) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    color = textColor.copy(alpha = if (message.sendStatus == SmsSendStatus.SENDING) 0.6f else 0.85f)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isOutgoing && message.sendStatus == SmsSendStatus.FAILED) {
            Surface(
                onClick = onRetryClick,
                color = Color.Transparent,
                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.sms_failed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/** The label under an outgoing message for its [status]: sending, sent or delivered. */
@androidx.annotation.StringRes
fun sendStatusLabel(status: SmsSendStatus): Int = when (status) {
    SmsSendStatus.DELIVERED -> R.string.sms_status_delivered
    SmsSendStatus.SENT -> R.string.sms_status_sent
    else -> R.string.sms_status_sending
}
