package no1.payamax.composables

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import no1.payamax.utils.CalendarType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import no1.payamax.R
import no1.payamax.cleanCompose.core.presentation.ui.theme.ColorSchemeExtension
import no1.payamax.cleanCompose.core.presentation.ui.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.model.PayamakThread
import no1.payamax.utils.localizedDigits

@Composable
fun ThreadComposable(
    thread: PayamakThread,
    onThreadClicked: (PayamakThread) -> Unit,
    isReportMode: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onThreadLongClicked: ((PayamakThread) -> Unit)? = null,
    onThreadDoubleClicked: ((PayamakThread) -> Unit)? = null,
    onSelectedToggle: ((Boolean) -> Unit)? = null,
    userOpinion: PayamakUsabilityClass? = null,
    onUserOpinionChanged: ((PayamakUsabilityClass) -> Unit)? = null,
    userComment: String = "",
    onUserCommentChanged: ((String) -> Unit)? = null,
    isReported: Boolean = false,
    now: Long = System.currentTimeMillis(),
    calendarType: CalendarType = CalendarType.PERSIAN,
    onDetectionReportClicked: ((PayamakThread) -> Unit)? = null,
) {
    val isUnread = thread.latestMessage.pp.payamak.let { !it.read && !it.isOutgoing }
    // Reports are about the received message, so report mode shows that one.
    val shownMessage = if (isReportMode) thread.latestMessage.pp.payamak else thread.newest
    val inSelectionMode = isReportMode || isSelectionMode
    val usabilityClass = if (isReportMode && userOpinion != null) userOpinion else thread.latestMessage.pp.activeUsabilityClass
    val (_, _, strokeColor) = ColorSchemeExtension.getUsabilityColors(usabilityClass)
    val spacing = MaterialTheme.spacing
    val unreadLabel = stringResource(R.string.unread_indicator)
    val photoUri = thread.origin.contact?.photoUri
    val activeBorderColor = if (isSelectionMode && !isReportMode) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall + 2.dp)
            .combinedClickable(
                onClick = {
                    if (inSelectionMode) {
                        onSelectedToggle?.invoke(!isSelected)
                    } else {
                        onThreadClicked(thread)
                    }
                },
                onLongClick = {
                    onThreadLongClicked?.invoke(thread)
                },
                // Off while selecting, so quick taps on a row toggle it without a delay.
                onDoubleClick = if (!inSelectionMode && onThreadDoubleClicked != null) {
                    { onThreadDoubleClicked(thread) }
                } else null
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                inSelectionMode && isSelected -> MaterialTheme.colorScheme.surfaceVariant
                isUnread -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    .compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isUnread) 2.dp else 1.dp),
        border = when {
            inSelectionMode && isSelected -> BorderStroke(1.5.dp, activeBorderColor)
            isUnread -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            else -> null
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.medium)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    if (inSelectionMode) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onSelectedToggle?.invoke(it) },
                            modifier = Modifier.padding(end = spacing.extraSmall)
                        )
                    }

                    // Contact Photo / Avatar
                    if (!photoUri.isNullOrEmpty()) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = thread.origin.displayable(),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = strokeColor.copy(alpha = 0.15f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                SenderAvatarContent(
                                    origin = thread.origin,
                                    color = strokeColor,
                                    letterStyle = MaterialTheme.typography.titleMedium,
                                    iconSize = 26.dp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(spacing.small + 4.dp))

                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isUnread) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .semantics { contentDescription = unreadLabel }
                                )
                            }
                            OriginText(
                                text = thread.origin.displayable(),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = if (isUnread) FontWeight.ExtraBold else FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            // Message Count Badge
                            if (thread.messageCount > 1) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = stringResource(R.string.message_count_format, thread.messageCount)
                                            .localizedDigits(currentAppLanguage()),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        val secondaryNumber = thread.origin.secondaryNumber()
                        if (secondaryNumber != null) {
                            OriginText(
                                text = secondaryNumber,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        RelativeTimeText(
                            timeInMillis = shownMessage.received,
                            now = now,
                            calendarType = calendarType,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isUnread) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (isUnread) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(spacing.small))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    if (isReported) {
                        ReportedPayamakIcon()
                    }
                    UsabilityPill(
                        usabilityClass = usabilityClass,
                        onClick = if (!inSelectionMode && onDetectionReportClicked != null) {
                            { onDetectionReportClicked(thread) }
                        } else null
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.mediumSmall))

            // Latest message, shown in full and in its own direction
            if (shownMessage.isOutgoing) {
                Text(
                    text = stringResource(R.string.thread_sent_by_you),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            DirectionalText(
                text = shownMessage.body,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium.copy(
                    lineHeight = 22.sp,
                    fontWeight = if (isUnread) FontWeight.Medium else FontWeight.Normal
                ),
                fontFamily = messageFontOf(shownMessage.isOutgoing),
                color = if (isUnread) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Report form under every message in report mode; filling it in selects the message.
            if (isReportMode) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = spacing.small),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                // Row: User opinionated detection
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.report_user_opinion),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(spacing.extraSmall))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        val activeOpinion = userOpinion ?: thread.latestMessage.pp.activeUsabilityClass
                        val opinionOptions = listOf(
                            PayamakUsabilityClass.Important,
                            PayamakUsabilityClass.Usable,
                            PayamakUsabilityClass.Spam
                        )
                        for (clazz in opinionOptions) {
                            val isChipSelected = activeOpinion == clazz
                            val (chipBg, chipText, chipStroke) = ColorSchemeExtension.getUsabilityColors(clazz)
                            FilterChip(
                                selected = isChipSelected,
                                onClick = { onUserOpinionChanged?.invoke(clazz) },
                                label = { Text(getUsabilityPersianTitle(clazz)) },
                                shape = RoundedCornerShape(999.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = chipBg,
                                    selectedLabelColor = chipText
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isChipSelected,
                                    selectedBorderColor = chipStroke
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.small))

                // Row: Comment box
                OutlinedTextField(
                    value = userComment,
                    onValueChange = { onUserCommentChanged?.invoke(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.report_comment_label)) },
                    placeholder = { Text(stringResource(R.string.report_comment_placeholder)) },
                    singleLine = false,
                    minLines = 1,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        }
    }
}
