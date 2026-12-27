package no1.payamax.composables

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import no1.payamax.R
import no1.payamax.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.model.Conversation
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.modules.auth.BrowserSignIn
import no1.payamax.modules.auth.SignInResult
import no1.payamax.modules.report.PayamakReportContract
import no1.payamax.modules.report.PayamakReportSubmissionItem
import no1.payamax.modules.report.ReportSubmissionResult
import no1.payamax.modules.report.UsableInfoSharingOption
import no1.payamax.modules.report.applySavedPayamakReports
import no1.payamax.modules.report.describeReportFailure
import org.koin.java.KoinJavaComponent

/** What the user is told after submitting. */
sealed interface ReportNotice {
    data class Submitted(val result: ReportSubmissionResult) : ReportNotice
    data object SignInCancelled : ReportNotice
    data object SignInFailed : ReportNotice

    /** Signed in, but the report could not be put together again by itself. */
    data object SubmitAgain : ReportNotice
}

/** A row that can be selected for a report: the last [message] of a conversation, or one of a conversation's. */
data class ReportCandidate(val key: String, val message: ReviewableProcessedPayamak)

fun Conversation.reportCandidate() = ReportCandidate(key, lastPayamak)

fun ReviewableProcessedPayamak.reportCandidate() = ReportCandidate(pp.id.toString(), this)

/**
 * Reports messages to the server in a batch. Holds the selection and the user's opinions in
 * report mode; [ConversationReportTopBar] and [ConversationReportDialog] are its UI.
 *
 * If the user has to sign in first, the browser opens over the app. The report waits here meanwhile,
 * and in [savedState] in case Android closes the app.
 */
class ConversationReportController(
    private val reportService: PayamakReportContract,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private enum class Stage { Editing, Submitting, SignInNeeded, SigningIn }

    private var stage by mutableStateOf(Stage.Editing)

    var isActive by mutableStateOf(false)
        private set
    val selectedKeys = mutableStateMapOf<String, Boolean>()

    // By payamak id.
    val opinions = mutableStateMapOf<Long, PayamakUsabilityClass>()
    val comments = mutableStateMapOf<Long, String>()
    val reportedPayamakIds = mutableStateMapOf<Long, Boolean>()

    var isConfirming by mutableStateOf(false)
    val isSubmitting get() = stage != Stage.Editing

    /** The browser has to be opened for sign-in; [onSignInOpened] follows. */
    val isSignInNeeded get() = stage == Stage.SignInNeeded
    val isSigningIn get() = stage == Stage.SigningIn
    var allowAllSpamInfo by mutableStateOf(true)
    var usableSharingOption by mutableStateOf(UsableInfoSharingOption.PARTIAL)

    /** Shown once by the UI, which then sets it to null. */
    var notice by mutableStateOf<ReportNotice?>(null)

    /** The report that waits for sign-in. New messages must not change it. */
    private var waitingItems: List<PayamakReportSubmissionItem>? = null

    /** The messages of that report if the app was closed meanwhile, until [resumeRestored] finds them again. */
    private var restoredPayamakIds: List<Long>? = null

    /** Signed in after the app was closed: [resumeRestored] is needed. */
    var isRestoredReportReady by mutableStateOf(false)
        private set

    init {
        savedState.get<String>(DRAFT_KEY)?.let { restore(Json.decodeFromString(it)) }
    }

    /** Starts report mode, with the candidate [key] selected if given. */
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

    /** Submits the selected ones of [candidates] and leaves report mode unless that failed. */
    suspend fun submit(candidates: List<ReportCandidate>) {
        if (isSubmitting) return
        submitItems(
            candidates.filter { it.key in selectedKeys }.map { (_, message) ->
                PayamakReportSubmissionItem(
                    message = message,
                    userOpinion = opinions[message.pp.id] ?: message.pp.activeUsabilityClass,
                    userComment = comments[message.pp.id] ?: ""
                )
            },
            isAfterSignIn = false,
        )
    }

    fun onSignInOpened() {
        stage = Stage.SigningIn
    }

    /** Continues the waiting report if the user signed in, and otherwise goes back to editing it. */
    suspend fun onSignInFinished(result: SignInResult) {
        // The user stopped waiting for it.
        if (stage != Stage.SigningIn && stage != Stage.SignInNeeded) return
        val items = waitingItems
        when (result) {
            SignInResult.Cancelled -> backToEditing(ReportNotice.SignInCancelled)
            SignInResult.Failed -> backToEditing(ReportNotice.SignInFailed)
            SignInResult.SignedIn ->
                if (items != null) submitItems(items, isAfterSignIn = true) else isRestoredReportReady = true
        }
    }

    /**
     * Continues a report from before the app was closed, once its messages are loaded. If one of
     * them is not among [candidates] any more, the user has to look at the report again.
     */
    suspend fun resumeRestored(candidates: List<ReportCandidate>) {
        if (!isRestoredReportReady) return
        isRestoredReportReady = false
        val messages = candidates.associate { it.message.pp.id to it.message }
        val items = restoredPayamakIds.orEmpty().mapNotNull { id ->
            messages[id]?.let { message ->
                PayamakReportSubmissionItem(message, opinions[id] ?: return@let null, comments[id].orEmpty())
            }
        }
        if (items.isEmpty() || items.size != restoredPayamakIds?.size) {
            backToEditing(ReportNotice.SubmitAgain)
        } else {
            submitItems(items, isAfterSignIn = true)
        }
    }

    /** Closes the dialog, also while waiting for the browser. */
    fun dismiss() {
        if (stage == Stage.Submitting) return
        backToEditing(null)
        isConfirming = false
    }

    private suspend fun submitItems(items: List<PayamakReportSubmissionItem>, isAfterSignIn: Boolean) {
        stage = Stage.Submitting
        val result = try {
            reportService.submitBatchReport(
                items = items,
                allowAllSpamInfo = allowAllSpamInfo,
                usableInfoSharingOption = usableSharingOption
            )
        } catch (e: Throwable) {
            backToEditing(null)
            throw e
        }
        if (result is ReportSubmissionResult.SignInRequired) {
            // Asking again right after a sign-in could go on forever.
            if (isAfterSignIn) backToEditing(ReportNotice.SignInFailed) else waitForSignIn(items)
            return
        }
        backToEditing(ReportNotice.Submitted(result))
        isConfirming = false
        if (result !is ReportSubmissionResult.Failure) {
            for (item in items) reportedPayamakIds[item.message.pp.id] = true
            stop()
        }
    }

    private fun waitForSignIn(items: List<PayamakReportSubmissionItem>) {
        waitingItems = items
        val draft = ReportDraft(
            payamakIds = items.map { it.message.pp.id },
            selectedKeys = selectedKeys.keys.toList(),
            opinions = opinions + items.associate { it.message.pp.id to it.userOpinion },
            comments = comments.toMap(),
            allowAllSpamInfo = allowAllSpamInfo,
            usableSharingOption = usableSharingOption,
        )
        savedState[DRAFT_KEY] = Json.encodeToString(draft)
        stage = Stage.SignInNeeded
    }

    private fun restore(draft: ReportDraft) {
        restoredPayamakIds = draft.payamakIds
        isActive = true
        selectOnly(draft.selectedKeys)
        opinions.putAll(draft.opinions)
        comments.putAll(draft.comments)
        allowAllSpamInfo = draft.allowAllSpamInfo
        usableSharingOption = draft.usableSharingOption
        isConfirming = true
        stage = Stage.SigningIn
    }

    private fun backToEditing(notice: ReportNotice?) {
        waitingItems = null
        restoredPayamakIds = null
        isRestoredReportReady = false
        savedState.remove<String>(DRAFT_KEY)
        stage = Stage.Editing
        this.notice = notice
    }

    private companion object {
        const val DRAFT_KEY = "report_waiting_for_sign_in"
    }
}

/** A report that waits for sign-in, as kept while Android has closed the app. */
@Serializable
private class ReportDraft(
    val payamakIds: List<Long>,
    val selectedKeys: List<String>,
    val opinions: Map<Long, PayamakUsabilityClass>,
    val comments: Map<Long, String>,
    val allowAllSpamInfo: Boolean,
    val usableSharingOption: UsableInfoSharingOption,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationReportTopBar(controller: ConversationReportController, candidates: List<ReportCandidate>) {
    val context = LocalContext.current
    val noSelectionMessage = stringResource(R.string.report_no_selection_toast)
    val allSelected = candidates.isNotEmpty() && controller.selectedKeys.size == candidates.size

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
                controller.selectOnly(if (allSelected) emptyList() else candidates.map { it.key })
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

/** The controller of this screen. It outlives the activity's recreation, as does its input. */
@Composable
fun conversationReportController(): ConversationReportController = viewModel {
    ConversationReportController(
        reportService = KoinJavaComponent.get(PayamakReportContract::class.java),
        savedState = createSavedStateHandle(),
    )
}

/** Opens the browser when a report needs sign-in, and continues the report afterwards. */
@Composable
private fun ReportSignIn(controller: ConversationReportController, candidates: List<ReportCandidate>?) {
    val browserSignIn = remember { KoinJavaComponent.get<BrowserSignIn>(BrowserSignIn::class.java) }
    // The controller's scope goes on when the activity is recreated.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        controller.viewModelScope.launch { controller.onSignInFinished(browserSignIn.finish(result.data)) }
    }
    LaunchedEffect(controller.isSignInNeeded) {
        if (!controller.isSignInNeeded) return@LaunchedEffect
        val intent = browserSignIn.intent()
        if (intent == null) {
            controller.onSignInFinished(SignInResult.Failed)
        } else {
            launcher.launch(intent)
            controller.onSignInOpened()
        }
    }
    LaunchedEffect(controller.isRestoredReportReady, candidates != null) {
        if (controller.isRestoredReportReady && candidates != null) {
            controller.viewModelScope.launch { controller.resumeRestored(candidates) }
        }
    }
}

/**
 * Asks what may be shared, then submits the selected ones of [candidates], which are null until
 * they are loaded.
 */
@Composable
fun ConversationReportDialog(controller: ConversationReportController, candidates: List<ReportCandidate>?) {
    val context = LocalContext.current
    val spacing = MaterialTheme.spacing
    val successMessage = stringResource(R.string.report_success_toast)
    val savedOfflineMessage = stringResource(R.string.report_saved_offline_toast)
    val signInCancelledMessage = stringResource(R.string.report_sign_in_cancelled_toast)
    val signInFailedMessage = stringResource(R.string.report_sign_in_failed_toast)
    val submitAgainMessage = stringResource(R.string.report_submit_again_toast)

    ReportSignIn(controller, candidates)

    LaunchedEffect(controller.notice) {
        val message = when (val notice = controller.notice ?: return@LaunchedEffect) {
            is ReportNotice.Submitted -> when (val result = notice.result) {
                is ReportSubmissionResult.Success -> successMessage
                is ReportSubmissionResult.SavedLocallyOnly ->
                    "$savedOfflineMessage\n${result.throwable.describeReportFailure()}"
                is ReportSubmissionResult.Failure -> result.throwable.describeReportFailure()
                ReportSubmissionResult.SignInRequired -> signInFailedMessage
            }
            ReportNotice.SignInCancelled -> signInCancelledMessage
            ReportNotice.SignInFailed -> signInFailedMessage
            ReportNotice.SubmitAgain -> submitAgainMessage
        }
        controller.notice = null
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    if (controller.isConfirming) {
        val currentLayoutDirection = LocalLayoutDirection.current
        val currentContext = LocalContext.current
        val currentConfiguration = LocalConfiguration.current

        AlertDialog(
            onDismissRequest = {
                if (!controller.isSubmitting) controller.dismiss()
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
                                    text = stringResource(
                                        if (controller.isSigningIn) R.string.report_dialog_signing_in
                                        else R.string.report_dialog_submitting
                                    ),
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
                            controller.viewModelScope.launch { controller.submit(candidates.orEmpty()) }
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
                        onClick = { controller.dismiss() },
                        enabled = !controller.isSubmitting || controller.isSigningIn
                    ) {
                        Text(stringResource(R.string.export_cancel))
                    }
                }
            }
        )
    }
}
