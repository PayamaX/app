package no1.payamax.composables

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import no1.payamax.R
import no1.payamax.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.model.Conversation
import no1.payamax.modules.report.PayamakReportContract
import no1.payamax.modules.report.PayamakReportSubmissionItem
import no1.payamax.modules.report.ReportSubmissionResult
import no1.payamax.modules.report.UsableInfoSharingOption
import no1.payamax.modules.report.applySavedPayamakReports
import no1.payamax.modules.report.describeReportFailure

/**
 * Reports conversations to the server in a batch. Holds the selection and the user's opinions in
 * report mode; [ConversationReportTopBar] and [ConversationReportDialog] are its UI.
 */
class ConversationReportController(private val reportService: PayamakReportContract) {
    var isActive by mutableStateOf(false)
        private set
    val selectedKeys = mutableStateMapOf<String, Boolean>()

    // By payamak id.
    val opinions = mutableStateMapOf<Long, PayamakUsabilityClass>()
    val comments = mutableStateMapOf<Long, String>()
    val reportedPayamakIds = mutableStateMapOf<Long, Boolean>()

    var isConfirming by mutableStateOf(false)
    var isSubmitting by mutableStateOf(false)
        private set
    var allowAllSpamInfo by mutableStateOf(true)
    var usableSharingOption by mutableStateOf(UsableInfoSharingOption.PARTIAL)

    /** Starts report mode, with the conversation [key] selected if given. */
    fun start(key: String? = null) {
        isActive = true
        selectOnly(listOfNotNull(key))
    }

    fun stop() {
        isActive = false
        selectedKeys.clear()
    }

    fun setSelected(key: String, selected: Boolean) {
        if (selected) selectedKeys[key] = true else selectedKeys.remove(key)
    }

    fun selectOnly(keys: List<String>) {
        selectedKeys.clear()
        keys.forEach { selectedKeys[it] = true }
    }

    /** Fills in the opinions and comments of messages that were reported before. */
    suspend fun loadSavedReports(payamakIds: List<Long>) {
        if (payamakIds.isEmpty()) return
        val saved = reportService.savedReportsByPayamakId()
        applySavedPayamakReports(
            saved = saved,
            payamakIds = payamakIds,
            userComments = comments,
            userOpinions = opinions,
        )
        for (id in payamakIds) {
            if (id in saved) reportedPayamakIds[id] = true
        }
    }

    /** Submits the selected ones of [conversations] and leaves report mode unless that failed. */
    suspend fun submit(conversations: List<Conversation>): ReportSubmissionResult {
        isSubmitting = true
        try {
            val items = conversations.filter { it.key in selectedKeys }.map { conversation ->
                val message = conversation.lastPayamak
                PayamakReportSubmissionItem(
                    message = message,
                    userOpinion = opinions[message.pp.id] ?: message.pp.activeUsabilityClass,
                    userComment = comments[message.pp.id] ?: ""
                )
            }
            val result = reportService.submitBatchReport(
                items = items,
                allowAllSpamInfo = allowAllSpamInfo,
                usableInfoSharingOption = usableSharingOption
            )
            if (result !is ReportSubmissionResult.Failure) {
                for (item in items) reportedPayamakIds[item.message.pp.id] = true
                stop()
            }
            return result
        } finally {
            isSubmitting = false
            isConfirming = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationReportTopBar(controller: ConversationReportController, visibleConversations: List<Conversation>) {
    val context = LocalContext.current
    val noSelectionMessage = stringResource(R.string.report_no_selection_toast)
    val allSelected = visibleConversations.isNotEmpty() && controller.selectedKeys.size == visibleConversations.size

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        navigationIcon = {
            IconButton(onClick = {
                controller.stop()
            }) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.report_mode_cancel)
                )
            }
        },
        title = {
            Column {
                Text(
                    text = stringResource(R.string.report_mode_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.report_mode_selected_count, controller.selectedKeys.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        actions = {
            IconButton(onClick = {
                controller.selectOnly(if (allSelected) emptyList() else visibleConversations.map { it.key })
            }) {
                Icon(
                    imageVector = if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                    contentDescription = stringResource(
                        if (allSelected) R.string.report_mode_deselect_all else R.string.report_mode_select_all
                    )
                )
            }
            IconButton(onClick = {
                if (controller.selectedKeys.isEmpty()) {
                    Toast.makeText(context, noSelectionMessage, Toast.LENGTH_SHORT).show()
                } else {
                    controller.isConfirming = true
                }
            }) {
                Icon(
                    imageVector = ReportIcon,
                    contentDescription = stringResource(R.string.report_mode_submit),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    )
}

/** Asks what may be shared, then submits the selected conversations. */
@Composable
fun ConversationReportDialog(controller: ConversationReportController, conversations: List<Conversation>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spacing = MaterialTheme.spacing
    val successMessage = stringResource(R.string.report_success_toast)
    val savedOfflineMessage = stringResource(R.string.report_saved_offline_toast)

    if (controller.isConfirming) {
        val currentLayoutDirection = LocalLayoutDirection.current
        val currentContext = LocalContext.current
        val currentConfiguration = LocalConfiguration.current

        AlertDialog(
            onDismissRequest = {
                if (!controller.isSubmitting) controller.isConfirming = false
            },
            title = {
                CompositionLocalProvider(
                    LocalLayoutDirection provides currentLayoutDirection,
                    LocalContext provides currentContext,
                    LocalConfiguration provides currentConfiguration
                ) {
                    Text(
                        text = stringResource(R.string.report_dialog_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            },
            text = {
                CompositionLocalProvider(
                    LocalLayoutDirection provides currentLayoutDirection,
                    LocalContext provides currentContext,
                    LocalConfiguration provides currentConfiguration
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.medium)
                    ) {
                        Text(
                            text = stringResource(R.string.report_dialog_desc, controller.selectedKeys.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        // Consent 1: Spam messages consent
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.small),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = controller.allowAllSpamInfo,
                                    onCheckedChange = { controller.allowAllSpamInfo = it },
                                    enabled = !controller.isSubmitting
                                )
                                Spacer(modifier = Modifier.width(spacing.extraSmall))
                                Column {
                                    Text(
                                        text = stringResource(R.string.report_dialog_spam_consent),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.report_dialog_spam_consent_desc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Consent 2: Usable SMS consent
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(spacing.small)) {
                                Text(
                                    text = stringResource(R.string.report_dialog_usable_consent),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = spacing.extraSmall)
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !controller.isSubmitting) {
                                            controller.usableSharingOption = UsableInfoSharingOption.PARTIAL
                                        }
                                ) {
                                    RadioButton(
                                        selected = controller.usableSharingOption == UsableInfoSharingOption.PARTIAL,
                                        onClick = { controller.usableSharingOption = UsableInfoSharingOption.PARTIAL },
                                        enabled = !controller.isSubmitting
                                    )
                                    Text(
                                        text = stringResource(R.string.report_dialog_usable_partial),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !controller.isSubmitting) {
                                            controller.usableSharingOption = UsableInfoSharingOption.FULL
                                        }
                                ) {
                                    RadioButton(
                                        selected = controller.usableSharingOption == UsableInfoSharingOption.FULL,
                                        onClick = { controller.usableSharingOption = UsableInfoSharingOption.FULL },
                                        enabled = !controller.isSubmitting
                                    )
                                    Text(
                                        text = stringResource(R.string.report_dialog_usable_full),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (controller.isSubmitting) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = spacing.small),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(spacing.medium))
                                Text(
                                    text = stringResource(R.string.report_dialog_submitting),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                CompositionLocalProvider(
                    LocalLayoutDirection provides currentLayoutDirection,
                    LocalContext provides currentContext,
                    LocalConfiguration provides currentConfiguration
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                val message = when (val result = controller.submit(conversations)) {
                                    is ReportSubmissionResult.Success -> successMessage
                                    is ReportSubmissionResult.SavedLocallyOnly ->
                                        "$savedOfflineMessage\n${result.throwable.describeReportFailure()}"
                                    is ReportSubmissionResult.Failure -> result.throwable.describeReportFailure()
                                }
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !controller.isSubmitting
                    ) {
                        Text(stringResource(R.string.report_dialog_confirm))
                    }
                }
            },
            dismissButton = {
                CompositionLocalProvider(
                    LocalLayoutDirection provides currentLayoutDirection,
                    LocalContext provides currentContext,
                    LocalConfiguration provides currentConfiguration
                ) {
                    TextButton(
                        onClick = { controller.isConfirming = false },
                        enabled = !controller.isSubmitting
                    ) {
                        Text(stringResource(R.string.export_cancel))
                    }
                }
            }
        )
    }
}
