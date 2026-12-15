package no1.payamax.composables

import android.content.ContentResolver
import android.database.Cursor
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import no1.payamax.R
import no1.payamax.cleanCompose.core.presentation.helper.AppRoute.ThreadConversationRoute
import no1.payamax.cleanCompose.core.presentation.ui.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.hasValue
import no1.payamax.model.PayamakThread
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.modules.report.applySavedPayamakReports
import no1.payamax.modules.report.PayamakReportContract
import no1.payamax.modules.report.PayamakReportSubmissionItem
import no1.payamax.modules.report.ReportSubmissionResult
import no1.payamax.modules.report.describeReportFailure
import no1.payamax.modules.report.UsableInfoSharingOption
import no1.payamax.services.PayamakColumns
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.utils.SmsDeleteHelper
import no1.payamax.modules.payamak.PayamakStoreService
import no1.payamax.utils.process
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.collectAsState
import org.koin.java.KoinJavaComponent
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import no1.payamax.vm.HomeListViewModel
import org.koin.java.KoinJavaComponent.inject

private fun threadOf(message: ReviewableProcessedPayamak, key: String = getThreadKey(message)): PayamakThread {
    val origin = message.pp.payamak.origin
    val address = origin.number?.let { if (it.prefix != null) "+${it.prefix}${it.main}" else it.main.toString() }
        ?: (origin.title ?: origin.displayable())
    return PayamakThread(key = key, address = address, origin = origin, latestMessage = message)
}

/**
 * Brings the kept home list up to date after returning to it, without reloading it: threads with
 * newer inbox messages move to the top, and threads whose latest message was deleted are dropped.
 * Scroll position is kept because the list is keyed by thread.
 */
private fun refreshFromInbox(
    homeList: HomeListViewModel,
    contentResolver: ContentResolver,
    detector: PayamakUsabilityProcessorContract,
) {
    val snapshot = homeList.threads.toList()
    if (snapshot.isEmpty()) return
    homeList.viewModelScope.launch(Dispatchers.IO) {
        try {
            val newestLoaded = snapshot.maxOf { it.latestMessage.pp.payamak.received }
            val fresh = LinkedHashMap<String, PayamakThread>()
            val freshRawAddresses = mutableSetOf<String>()
            contentResolver.query(
                "content://sms/inbox".toUri(), HomeListViewModel.INBOX_PROJECTION,
                "date > ?", arrayOf(newestLoaded.toString()), "date desc"
            )?.use { newer ->
                val columns = PayamakColumns(newer)
                while (newer.moveToNext()) {
                    newer.getString(columns.addressIndex)?.let { freshRawAddresses += it }
                    val message = process(newer, contentResolver, columns, detector)
                    val key = getThreadKey(message)
                    if (key !in fresh) fresh[key] = threadOf(message, key)
                }
            }

            val ids = snapshot.map { it.latestMessage.pp.id }
            val stillThere = mutableSetOf<Long>()
            ids.chunked(500).forEach { chunk ->
                contentResolver.query(
                    "content://sms".toUri(), arrayOf("_id"),
                    "_id IN (${chunk.joinToString(",")})", null, null
                )?.use { c -> while (c.moveToNext()) stillThere += c.getLong(0) }
            }
            val gone = snapshot.filter { it.latestMessage.pp.id !in stillThere }.map { it.key }.toSet()

            if (fresh.isEmpty() && gone.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                val drop = fresh.keys + gone
                homeList.threads.removeAll { it.key in drop }
                homeList.threads.addAll(0, fresh.values)
                homeList.inboxCursor(contentResolver)?.let { cursor ->
                    synchronized(cursor) {
                        homeList.seenThreadKeys += fresh.keys
                        homeList.seenRawAddresses += freshRawAddresses
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("HomeList", "Refreshing the home list failed", e)
        }
    }
}

fun getThreadKey(msg: ReviewableProcessedPayamak): String {
    val origin = msg.pp.payamak.origin
    if (origin.contact != null && origin.contact.hasValue) {
        return "contact_${origin.contact.id}"
    }
    val numberStr = origin.number?.displayable() ?: ""
    val digits = (if (numberStr.isNotEmpty()) numberStr else (origin.title ?: "")).filter { it.isDigit() }
    if (digits.length >= 7) {
        return "num_${digits.takeLast(10)}"
    }
    val title = origin.title ?: origin.displayable()
    if (title.isNotBlank()) {
        return "title_${title.trim().lowercase()}"
    }
    return "addr_${msg.pp.id}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilteredPayamaksComposable(
    cursor: Cursor,
    contentResolver: ContentResolver,
    navController: NavHostController,
    types: List<PayamakUsabilityClass>,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reportSuccessMessage = stringResource(R.string.report_success_toast)
    val reportSavedOfflineMessage = stringResource(R.string.report_saved_offline_toast)
    val reportNoSelectionMessage = stringResource(R.string.report_no_selection_toast)
    val deleteNoSelectionMessage = stringResource(R.string.delete_no_selection_toast)
    val deleteSuccessMessage = stringResource(R.string.delete_success_toast)
    val deleteFailedMessage = stringResource(R.string.delete_failed_toast)
    val deleteRequiresDefaultSmsMessage = stringResource(R.string.delete_requires_default_sms_toast)
    val emptyMessagesMessage = stringResource(R.string.empty_messages)

    // List state lives in a ViewModel so returning from a conversation keeps the loaded threads
    // and the scroll position instead of rebuilding the list from the top.
    val homeList: HomeListViewModel = viewModel()
    val threads = homeList.threads
    val seenThreadKeys = homeList.seenThreadKeys
    val seenRawAddresses = homeList.seenRawAddresses
    var cursorOffset by homeList::cursorOffset
    var hasMoreToLoad by homeList::hasMoreToLoad
    var isLoadingMore by homeList::isLoadingMore

    val engine by inject<PayamakUsabilityProcessorContract>(PayamakUsabilityProcessorContract::class.java)
    val reportService by inject<PayamakReportContract>(PayamakReportContract::class.java)
    val payamakColumns = remember(cursor) { PayamakColumns(cursor) }

    val userPreferences by inject<no1.payamax.utils.UserPreferences>(no1.payamax.utils.UserPreferences::class.java)

    var searchQuery by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    var showDefaultSmsPrompt by remember { mutableStateOf(false) }

    // Spam delete menu & selection state
    var showSpamMenu by remember { mutableStateOf(false) }
    var isDeleteMode by remember { mutableStateOf(false) }
    val selectedDeleteThreadKeys = remember { mutableStateMapOf<String, Boolean>() }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var pendingDeleteAll by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var pendingDeleteAfterDefaultSms by remember { mutableStateOf<Boolean?>(null) }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (no1.payamax.utils.DefaultSmsHelper.isDefaultSmsApp(context)) {
            no1.payamax.services.SmsNotificationManager.ensureChannel(context)
        }
    }

    LaunchedEffect(Unit) {
        val isDefault = no1.payamax.utils.DefaultSmsHelper.isDefaultSmsApp(context)
        if (isDefault) {
            no1.payamax.services.SmsNotificationManager.ensureChannel(context)
        } else if (userPreferences.shouldShowDefaultSmsPrompt()) {
            showDefaultSmsPrompt = true
        }
    }

    // Re-run detection whenever this screen is resumed (e.g. after the user re-classified a
    // sender in a conversation). Detection runs off the main thread so returning is instant.
    // Counted in the ViewModel so coming back from another screen counts as a resume too.
    var resumeCount by remember { mutableIntStateOf(homeList.resumeCount) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                homeList.resumeCount++
                resumeCount = homeList.resumeCount
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Keep the stored verdicts in step with the inbox (new, deleted and re-read messages).
    val payamakStore = remember { KoinJavaComponent.get<PayamakStoreService>(PayamakStoreService::class.java) }
    val storeState by payamakStore.state.collectAsState()
    LaunchedEffect(resumeCount) {
        if (resumeCount > 1) {
            payamakStore.startSync()
            refreshFromInbox(homeList, contentResolver, engine)
        }
    }
    // Re-apply verdicts after returning to the list or after a store sync finishes.
    val lastStoreSync = (storeState as? PayamakStoreService.SyncState.Done)?.finishedAt ?: 0L
    LaunchedEffect(resumeCount, lastStoreSync) {
        if ((resumeCount <= 1 && lastStoreSync == 0L) || threads.isEmpty()) return@LaunchedEffect
        val snapshot = threads.toList()
        val updated = withContext(Dispatchers.Default) {
            snapshot.mapNotNull { thread ->
                val oldMsg = thread.latestMessage
                val updatedUsability = engine.detect(oldMsg.pp.payamak)
                if (updatedUsability != oldMsg.pp.usability || oldMsg.pp.expectedPayamakUsabilityClass != null) {
                    thread.copy(
                        latestMessage = oldMsg.copy(
                            pp = oldMsg.pp.copy(
                                usability = updatedUsability,
                                expectedPayamakUsabilityClass = null
                            )
                        )
                    )
                } else null
            }.associateBy { it.key }
        }
        if (updated.isEmpty()) return@LaunchedEffect
        for (i in threads.indices) {
            val replacement = updated[threads[i].key] ?: continue
            threads[i] = replacement.copy(
                latestMessage = replacement.latestMessage.copy(
                    pp = replacement.latestMessage.pp.copy(
                        payamak = replacement.latestMessage.pp.payamak.copy(
                            read = threads[i].latestMessage.pp.payamak.read
                        )
                    )
                )
            )
        }
    }

    fun markThreadReadLocally(key: String) {
        val index = threads.indexOfFirst { it.key == key }
        if (index < 0) return
        val thread = threads[index]
        val payamak = thread.latestMessage.pp.payamak
        if (payamak.read) return
        threads[index] = thread.copy(
            latestMessage = thread.latestMessage.copy(
                pp = thread.latestMessage.pp.copy(payamak = payamak.copy(read = true))
            )
        )
    }

    // Batch report mode state
    var isReportMode by remember { mutableStateOf(false) }
    val selectedThreadKeys = remember { mutableStateMapOf<String, Boolean>() }
    val userOpinions = remember { mutableStateMapOf<Long, PayamakUsabilityClass>() }
    val userComments = remember { mutableStateMapOf<Long, String>() }
    val reportedPayamakIds = remember { mutableStateMapOf<Long, Boolean>() }

    var showReportConfirmDialog by remember { mutableStateOf(false) }
    var allowAllSpamInfo by remember { mutableStateOf(true) }
    var usableSharingOption by remember { mutableStateOf(UsableInfoSharingOption.PARTIAL) }
    var isSubmittingReport by remember { mutableStateOf(false) }

    // Intercept back button when in report or delete mode
    BackHandler(enabled = isReportMode || isDeleteMode) {
        if (isDeleteMode) {
            isDeleteMode = false
            selectedDeleteThreadKeys.clear()
        } else {
            isReportMode = false
            selectedThreadKeys.clear()
        }
    }

    // The first page shows only important & usable messages; everything else (spam & unknown)
    // lives behind the "other messages" icon next to search.
    var showOthers by rememberSaveable { mutableStateOf(types.contains(PayamakUsabilityClass.Spam)) }

    BackHandler(enabled = showOthers && !isReportMode && !isDeleteMode) {
        showOthers = false
    }

    val activeTypes = if (showOthers) {
        listOf(PayamakUsabilityClass.Spam, PayamakUsabilityClass.Unknown)
    } else {
        listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable)
    }

    val filteredThreads by remember(threads.size, showOthers, searchQuery) {
        derivedStateOf {
            threads.filter { thread ->
                activeTypes.contains(thread.latestMessage.pp.activeUsabilityClass) &&
                        (searchQuery.isEmpty() ||
                                thread.origin.displayable().contains(searchQuery, ignoreCase = true) ||
                                thread.address.contains(searchQuery, ignoreCase = true) ||
                                thread.latestMessage.pp.payamak.body.contains(searchQuery, ignoreCase = true))
            }
        }
    }

    fun loadNextBatch() {
        if (isLoadingMore || !hasMoreToLoad) return
        if (cursorOffset >= cursor.count) {
            hasMoreToLoad = false
            return
        }

        isLoadingMore = true
        homeList.viewModelScope.launch(Dispatchers.Default) {
            val newThreads = mutableListOf<PayamakThread>()
            var currentOffset = cursorOffset
            var reachedEnd = false

            synchronized(cursor) {
                if (!cursor.isClosed && cursor.moveToPosition(currentOffset)) {
                    val targetNewThreads = if (currentOffset == 0) 25 else 15
                    val maxScanLimit = 500
                    var scanned = 0

                    do {
                        val addressValue = cursor.getString(payamakColumns.addressIndex) ?: ""
                        if (!seenRawAddresses.contains(addressValue)) {
                            seenRawAddresses.add(addressValue)
                            val message = process(
                                cursor,
                                contentResolver,
                                payamakColumns,
                                engine
                            )
                            val key = getThreadKey(message)
                            if (!seenThreadKeys.contains(key)) {
                                seenThreadKeys.add(key)
                                newThreads.add(threadOf(message, key))
                            }
                        }
                        currentOffset++
                        scanned++
                    } while (cursor.moveToNext() && newThreads.size < targetNewThreads && scanned < maxScanLimit)

                    if (currentOffset >= cursor.count) {
                        reachedEnd = true
                    }
                } else {
                    reachedEnd = true
                }
            }

            withContext(Dispatchers.Main) {
                cursorOffset = currentOffset
                if (reachedEnd) {
                    hasMoreToLoad = false
                }
                if (newThreads.isNotEmpty()) {
                    threads.addAll(newThreads)
                }
                isLoadingMore = false
            }
        }
    }

    val spacing = MaterialTheme.spacing

    LaunchedEffect(showOthers, threads.size) {
        if (filteredThreads.size < 10 && hasMoreToLoad && !isLoadingMore) {
            loadNextBatch()
        }
    }

    val reportMessageIds = threads.map { it.latestMessage.pp.id }
    LaunchedEffect(reportMessageIds) {
        if (reportMessageIds.isEmpty()) return@LaunchedEffect
        val saved = reportService.savedReportsByPayamakId()
        applySavedPayamakReports(
            saved = saved,
            payamakIds = reportMessageIds,
            userComments = userComments,
            userOpinions = userOpinions,
        )
        for (id in reportMessageIds) {
            if (id in saved) reportedPayamakIds[id] = true
        }
    }

    if (showDefaultSmsPrompt) {
        val currentLayoutDirection = LocalLayoutDirection.current
        val currentContext = LocalContext.current
        val currentConfiguration = LocalConfiguration.current

        AlertDialog(
            onDismissRequest = {
                showDefaultSmsPrompt = false
            },
            icon = {
                Icon(
                    imageVector = Icons.Default.Email,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                CompositionLocalProvider(
                    LocalLayoutDirection provides currentLayoutDirection,
                    LocalContext provides currentContext,
                    LocalConfiguration provides currentConfiguration
                ) {
                    Text(
                        text = stringResource(R.string.default_sms_dialog_title),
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
                    Text(
                        text = stringResource(R.string.default_sms_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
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
                            showDefaultSmsPrompt = false
                            val intent = no1.payamax.utils.DefaultSmsHelper.createRequestDefaultSmsIntent(context)
                            if (intent != null) {
                                try {
                                    defaultSmsLauncher.launch(intent)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.default_sms_action_set))
                    }
                }
            },
            dismissButton = {
                CompositionLocalProvider(
                    LocalLayoutDirection provides currentLayoutDirection,
                    LocalContext provides currentContext,
                    LocalConfiguration provides currentConfiguration
                ) {
                    Row {
                        TextButton(
                            onClick = {
                                showDefaultSmsPrompt = false
                                userPreferences.setDismissDefaultSmsPrompt(neverShowAgain = true)
                            }
                        ) {
                            Text(stringResource(R.string.default_sms_action_never))
                        }
                        TextButton(
                            onClick = {
                                showDefaultSmsPrompt = false
                            }
                        ) {
                            Text(stringResource(R.string.default_sms_action_later))
                        }
                    }
                }
            }
        )
    }

    if (showReportConfirmDialog) {
        val currentLayoutDirection = LocalLayoutDirection.current
        val currentContext = LocalContext.current
        val currentConfiguration = LocalConfiguration.current

        AlertDialog(
            onDismissRequest = {
                if (!isSubmittingReport) showReportConfirmDialog = false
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
                            text = stringResource(R.string.report_dialog_desc, selectedThreadKeys.size),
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
                                    checked = allowAllSpamInfo,
                                    onCheckedChange = { allowAllSpamInfo = it },
                                    enabled = !isSubmittingReport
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
                                        .clickable(enabled = !isSubmittingReport) {
                                            usableSharingOption = UsableInfoSharingOption.PARTIAL
                                        }
                                ) {
                                    RadioButton(
                                        selected = usableSharingOption == UsableInfoSharingOption.PARTIAL,
                                        onClick = { usableSharingOption = UsableInfoSharingOption.PARTIAL },
                                        enabled = !isSubmittingReport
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
                                        .clickable(enabled = !isSubmittingReport) {
                                            usableSharingOption = UsableInfoSharingOption.FULL
                                        }
                                ) {
                                    RadioButton(
                                        selected = usableSharingOption == UsableInfoSharingOption.FULL,
                                        onClick = { usableSharingOption = UsableInfoSharingOption.FULL },
                                        enabled = !isSubmittingReport
                                    )
                                    Text(
                                        text = stringResource(R.string.report_dialog_usable_full),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (isSubmittingReport) {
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
                            isSubmittingReport = true
                            scope.launch {
                                val selectedThreads = threads.filter { selectedThreadKeys.containsKey(it.key) }
                                val itemsToSubmit = selectedThreads.map { thread ->
                                    val msg = thread.latestMessage
                                    PayamakReportSubmissionItem(
                                        message = msg,
                                        userOpinion = userOpinions[msg.pp.id] ?: msg.pp.activeUsabilityClass,
                                        userComment = userComments[msg.pp.id] ?: ""
                                    )
                                }
                                val result = reportService.submitBatchReport(
                                    items = itemsToSubmit,
                                    allowAllSpamInfo = allowAllSpamInfo,
                                    usableInfoSharingOption = usableSharingOption
                                )
                                isSubmittingReport = false
                                showReportConfirmDialog = false
                                if (result is ReportSubmissionResult.Success || result is ReportSubmissionResult.SavedLocallyOnly) {
                                    for (item in itemsToSubmit) {
                                        reportedPayamakIds[item.message.pp.id] = true
                                    }
                                }
                                when (result) {
                                    is ReportSubmissionResult.Success -> {
                                        Toast.makeText(context, reportSuccessMessage, Toast.LENGTH_LONG).show()
                                        isReportMode = false
                                        selectedThreadKeys.clear()
                                    }
                                    is ReportSubmissionResult.SavedLocallyOnly -> {
                                        Toast.makeText(
                                            context,
                                            "$reportSavedOfflineMessage\n${result.throwable.describeReportFailure()}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        isReportMode = false
                                        selectedThreadKeys.clear()
                                    }
                                    is ReportSubmissionResult.Failure -> {
                                        Toast.makeText(
                                            context,
                                            result.throwable.describeReportFailure(),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            }
                        },
                        enabled = !isSubmittingReport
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
                        onClick = { showReportConfirmDialog = false },
                        enabled = !isSubmittingReport
                    ) {
                        Text(stringResource(R.string.export_cancel))
                    }
                }
            }
        )
    }

    fun executeConfirmedDeletion(deleteAll: Boolean) {
        isDeleting = true
        scope.launch {
            val result = if (deleteAll) {
                SmsDeleteHelper.deleteAllThreadsInCategory(
                    contentResolver = contentResolver,
                    loadedThreads = threads.toList(),
                    targetTypes = listOf(PayamakUsabilityClass.Spam, PayamakUsabilityClass.Unknown),
                    searchQuery = searchQuery,
                    engine = engine
                )
            } else {
                val selectedList = threads.filter { selectedDeleteThreadKeys.containsKey(it.key) }
                SmsDeleteHelper.deleteSelectedThreads(
                    contentResolver = contentResolver,
                    threadsToDelete = selectedList
                )
            }

            isDeleting = false
            showDeleteConfirmDialog = false

            if (result.deletedSmsCount > 0) {
                seenThreadKeys.addAll(result.deletedThreadKeys)
                seenRawAddresses.addAll(result.deletedRawAddresses)
                threads.removeAll { result.deletedThreadKeys.contains(it.key) }
                isDeleteMode = false
                selectedDeleteThreadKeys.clear()
                Toast.makeText(context, deleteSuccessMessage, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, deleteFailedMessage, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val deleteDefaultSmsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val deleteAllPending = pendingDeleteAfterDefaultSms
        pendingDeleteAfterDefaultSms = null
        if (no1.payamax.utils.DefaultSmsHelper.isDefaultSmsApp(context)) {
            no1.payamax.services.SmsNotificationManager.ensureChannel(context)
            if (deleteAllPending != null) {
                executeConfirmedDeletion(deleteAllPending)
            }
        } else {
            Toast.makeText(context, deleteRequiresDefaultSmsMessage, Toast.LENGTH_LONG).show()
        }
    }

    if (showDeleteConfirmDialog) {
        val currentLayoutDirection = LocalLayoutDirection.current
        val currentContext = LocalContext.current
        val currentConfiguration = LocalConfiguration.current

        AlertDialog(
            onDismissRequest = {
                if (!isDeleting) showDeleteConfirmDialog = false
            },
            icon = {
                Icon(
                    imageVector = if (pendingDeleteAll) Icons.Default.DeleteSweep else Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                CompositionLocalProvider(
                    LocalLayoutDirection provides currentLayoutDirection,
                    LocalContext provides currentContext,
                    LocalConfiguration provides currentConfiguration
                ) {
                    Text(
                        text = stringResource(R.string.delete_confirm_dialog_title),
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
                        verticalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Text(
                            text = if (pendingDeleteAll) {
                                stringResource(R.string.delete_all_confirm_desc)
                            } else {
                                stringResource(R.string.delete_selected_confirm_desc, selectedDeleteThreadKeys.size)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isDeleting) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = spacing.extraSmall),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.error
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
                            if (no1.payamax.utils.DefaultSmsHelper.isDefaultSmsApp(context)) {
                                executeConfirmedDeletion(pendingDeleteAll)
                            } else {
                                showDeleteConfirmDialog = false
                                val intent = no1.payamax.utils.DefaultSmsHelper.createRequestDefaultSmsIntent(context)
                                if (intent != null) {
                                    pendingDeleteAfterDefaultSms = pendingDeleteAll
                                    try {
                                        deleteDefaultSmsLauncher.launch(intent)
                                    } catch (_: Exception) {
                                        pendingDeleteAfterDefaultSms = null
                                        Toast.makeText(context, deleteRequiresDefaultSmsMessage, Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    Toast.makeText(context, deleteRequiresDefaultSmsMessage, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !isDeleting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(stringResource(R.string.action_yes))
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
                        onClick = { showDeleteConfirmDialog = false },
                        enabled = !isDeleting
                    ) {
                        Text(stringResource(R.string.action_no))
                    }
                }
            }
        )
    }

    PayamaxScaffold(
        title = when {
            isDeleteMode -> stringResource(R.string.delete_mode_title)
            isReportMode -> stringResource(R.string.report_mode_title)
            else -> stringResource(R.string.app_title_full)
        },
        modifier = modifier,
        topBarHeader = {
            Column {
                if (isDeleteMode) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        navigationIcon = {
                            IconButton(onClick = {
                                isDeleteMode = false
                                selectedDeleteThreadKeys.clear()
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.nav_back)
                                )
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = stringResource(R.string.delete_mode_title),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = stringResource(R.string.delete_mode_selected_count, selectedDeleteThreadKeys.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        actions = {
                            val allFilteredSelected = selectedDeleteThreadKeys.size == filteredThreads.size && filteredThreads.isNotEmpty()
                            IconButton(onClick = {
                                if (allFilteredSelected) {
                                    selectedDeleteThreadKeys.clear()
                                } else {
                                    selectedDeleteThreadKeys.clear()
                                    filteredThreads.forEach { selectedDeleteThreadKeys[it.key] = true }
                                }
                            }) {
                                Icon(
                                    imageVector = if (allFilteredSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                    contentDescription = stringResource(
                                        if (allFilteredSelected) R.string.report_mode_deselect_all else R.string.report_mode_select_all
                                    )
                                )
                            }
                            IconButton(onClick = {
                                if (selectedDeleteThreadKeys.isEmpty()) {
                                    Toast.makeText(context, deleteNoSelectionMessage, Toast.LENGTH_SHORT).show()
                                } else {
                                    pendingDeleteAll = false
                                    showDeleteConfirmDialog = true
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.delete_mode_action),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    )
                } else if (isReportMode) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        navigationIcon = {
                            IconButton(onClick = {
                                isReportMode = false
                                selectedThreadKeys.clear()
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
                                    text = stringResource(R.string.report_mode_selected_count, selectedThreadKeys.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = {
                                if (selectedThreadKeys.size == filteredThreads.size && filteredThreads.isNotEmpty()) {
                                    selectedThreadKeys.clear()
                                } else {
                                    selectedThreadKeys.clear()
                                    filteredThreads.forEach { selectedThreadKeys[it.key] = true }
                                }
                            }) {
                                Icon(
                                    imageVector = if (selectedThreadKeys.size == filteredThreads.size && filteredThreads.isNotEmpty())
                                        Icons.Default.Deselect else Icons.Default.SelectAll,
                                    contentDescription = stringResource(
                                        if (selectedThreadKeys.size == filteredThreads.size && filteredThreads.isNotEmpty())
                                            R.string.report_mode_deselect_all else R.string.report_mode_select_all
                                    )
                                )
                            }
                            IconButton(onClick = {
                                if (selectedThreadKeys.isEmpty()) {
                                    Toast.makeText(context, reportNoSelectionMessage, Toast.LENGTH_SHORT).show()
                                } else {
                                    showReportConfirmDialog = true
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(R.string.report_mode_submit),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    )
                } else {
                    CenterAlignedTopAppBar(
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        navigationIcon = {
                            if (showOthers) {
                                IconButton(onClick = { showOthers = false }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.nav_back)
                                    )
                                }
                            } else {
                                IconButton(onClick = onOpenSettings) {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = stringResource(R.string.profile_settings_title)
                                    )
                                }
                            }
                        },
                        title = {
                            Text(
                                text = stringResource(
                                    if (showOthers) R.string.category_other else R.string.app_title_full
                                ),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        actions = {
                            IconButton(onClick = { isSearchActive = !isSearchActive }) {
                                Icon(
                                    imageVector = if (isSearchActive) Icons.Default.Clear else Icons.Default.Search,
                                    contentDescription = stringResource(R.string.nav_search)
                                )
                            }
                            if (!showOthers) {
                                IconButton(onClick = { showOthers = true }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Archive,
                                        contentDescription = stringResource(R.string.category_other)
                                    )
                                }
                            }
                            if (showOthers) {
                                Box {
                                    IconButton(onClick = { showSpamMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = stringResource(R.string.conversation_menu_more)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showSpamMenu,
                                        onDismissRequest = { showSpamMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.spam_menu_select_messages),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.Checklist,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                showSpamMenu = false
                                                if (filteredThreads.isEmpty()) {
                                                    Toast.makeText(context, emptyMessagesMessage, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    isDeleteMode = true
                                                    selectedDeleteThreadKeys.clear()
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.spam_menu_report_to_server),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.Flag,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            },
                                            onClick = {
                                                showSpamMenu = false
                                                if (filteredThreads.isEmpty()) {
                                                    Toast.makeText(context, emptyMessagesMessage, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    isDeleteMode = false
                                                    selectedDeleteThreadKeys.clear()
                                                    isReportMode = true
                                                    selectedThreadKeys.clear()
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.spam_menu_delete_all),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteSweep,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            },
                                            onClick = {
                                                showSpamMenu = false
                                                if (filteredThreads.isEmpty() && !hasMoreToLoad) {
                                                    Toast.makeText(context, emptyMessagesMessage, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    pendingDeleteAll = true
                                                    showDeleteConfirmDialog = true
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )

                    if (isSearchActive) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
                            placeholder = { Text(stringResource(R.string.search_placeholder)) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.nav_clear))
                                    }
                                }
                            }
                        )
                    }

                    val running = storeState as? PayamakStoreService.SyncState.Running
                    if (running != null && running.total > 0) {
                        LinearProgressIndicator(
                            progress = { running.processed.toFloat() / running.total },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium)
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (!isReportMode && !isDeleteMode && !isSearchActive) {
                FloatingActionButton(
                    onClick = {
                        navController.navigate(no1.payamax.cleanCompose.core.presentation.helper.AppRoute.ComposeMessageRoute)
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.compose_new_message)
                    )
                }
            }
        }
    ) { padding ->
        if (filteredThreads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(40.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.padding(spacing.extraLarge)
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.large),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            )
                            Spacer(modifier = Modifier.height(spacing.medium))
                            Text(
                                text = stringResource(R.string.empty_messages),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            ThreadInfiniteList(
                threads = filteredThreads,
                onLoadMore = {
                    loadNextBatch()
                },
                onThreadClicked = { thread ->
                    markThreadReadLocally(thread.key)
                    navController.navigate(
                        ThreadConversationRoute(
                            address = thread.address,
                            title = thread.origin.displayable()
                        )
                    )
                },
                paddings = padding,
                listState = homeList.listState,
                // Leave room at the end so the compose button doesn't cover the last message.
                bottomContentPadding = 88.dp,
                isLoading = isLoadingMore,
                isReportMode = isReportMode,
                isSelectionMode = isDeleteMode,
                selectedKeys = if (isDeleteMode) selectedDeleteThreadKeys.keys else selectedThreadKeys.keys,
                onThreadLongClicked = { thread ->
                    if (isDeleteMode) {
                        val currentlySelected = selectedDeleteThreadKeys.containsKey(thread.key)
                        if (currentlySelected) {
                            selectedDeleteThreadKeys.remove(thread.key)
                        } else {
                            selectedDeleteThreadKeys[thread.key] = true
                        }
                    } else {
                        isReportMode = true
                        selectedThreadKeys.clear()
                        selectedThreadKeys[thread.key] = true
                    }
                },
                onThreadSelectToggle = { key, isChecked ->
                    if (isDeleteMode) {
                        if (isChecked) {
                            selectedDeleteThreadKeys[key] = true
                        } else {
                            selectedDeleteThreadKeys.remove(key)
                        }
                    } else {
                        if (isChecked) {
                            selectedThreadKeys[key] = true
                        } else {
                            selectedThreadKeys.remove(key)
                        }
                    }
                },
                userOpinions = userOpinions,
                onUserOpinionChanged = { id, opinion ->
                    userOpinions[id] = opinion
                    threads.firstOrNull { it.latestMessage.pp.id == id }?.let { selectedThreadKeys[it.key] = true }
                },
                userComments = userComments,
                onUserCommentChanged = { id, comment ->
                    userComments[id] = comment
                    if (comment.isNotBlank()) {
                        threads.firstOrNull { it.latestMessage.pp.id == id }?.let { selectedThreadKeys[it.key] = true }
                    }
                },
                reportedPayamakIds = reportedPayamakIds.keys,
                onDetectionReportClicked = { thread ->
                    navController.navigate(
                        no1.payamax.cleanCompose.core.presentation.helper.AppRoute.MessageRoute(
                            thread.latestMessage.pp.id
                        )
                    )
                }
            )
        }
    }
}
