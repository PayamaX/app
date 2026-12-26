package no1.payamax.composables

import android.content.ContentResolver
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import no1.payamax.model.PayamaksFilter
import androidx.lifecycle.repeatOnLifecycle
import no1.payamax.utils.smsChanges
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import no1.payamax.R
import no1.payamax.access.RequiredPermissions
import no1.payamax.cleanCompose.core.presentation.helper.AppRoute.ConversationRoute
import no1.payamax.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.modules.payamak.SyncState
import no1.payamax.vm.HomeViewModel
import org.koin.java.KoinJavaComponent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilteredPayamaksComposable(
	homeViewModel: HomeViewModel,
	payamakStore: PayamakStoreContract,
	deleteController: ConversationDeleteController,
	reportController: ConversationReportController,
	contentResolver: ContentResolver,
	navController: NavHostController,
	filter: PayamaksFilter,
	modifier: Modifier = Modifier,
	onOpenSettings: () -> Unit = {},
	onOpenRankedOrigins: () -> Unit = {},
	/** Null where the build has no Lab. */
	onOpenLab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val emptyMessagesMessage = stringResource(R.string.empty_messages)

    // List state lives in a ViewModel so returning from a conversation keeps the conversations
    // and the scroll position instead of rebuilding the list from the top.


    var searchQuery by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }

    val canDelete = remember { KoinJavaComponent.get<RequiredPermissions>(RequiredPermissions::class.java).canChangePayamaks }
    var showSpamMenu by remember { mutableStateOf(false) }
    var showHomeMenu by remember { mutableStateOf(false) }

    // Shown only while PaX has access to SMS (see EnsurePermissions).
    LaunchedEffect(Unit) {
        no1.payamax.services.PayamakNotificationManager.ensureChannel(context)
    }

    // Refresh whenever this screen is resumed (e.g. after the user re-classified a sender in a
    // conversation, or new messages arrived).
    // Counted in the ViewModel so coming back from another screen counts as a resume too.
    var resumeCount by remember { mutableIntStateOf(homeViewModel.resumeCount) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                homeViewModel.resumeCount++
                resumeCount = homeViewModel.resumeCount
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val storeState by payamakStore.syncState.collectAsState()
    LaunchedEffect(resumeCount) {
        if (resumeCount > 1) homeViewModel.onReturned()
    }
    // Show messages that arrive, are sent or are deleted while the list is open.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            contentResolver.smsChanges().collect { homeViewModel.onMessagesChanged() }
        }
    }

    // Intercept back button when in report or delete mode
    BackHandler(enabled = reportController.isActive || deleteController.isActive) {
        deleteController.stop()
        reportController.stop()
    }

    // The first page shows only important & usable messages; everything else (spam & unknown)
    // lives behind the "other messages" icon next to search.
    var showOthers by rememberSaveable { mutableStateOf(filter.types.contains(PayamakUsabilityClass.Spam)) }

    BackHandler(enabled = showOthers && !reportController.isActive && !deleteController.isActive) {
        showOthers = false
    }

    val activeTypes = if (showOthers) {
        listOf(PayamakUsabilityClass.Spam, PayamakUsabilityClass.Unknown)
    } else {
        listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable)
    }

    // The conversations come from the stored messages, filtered there and kept up to date.
    // A search matches the sender or the text.
    val shownFilter = filter.copy(
        types = activeTypes,
        bodyQuery = searchQuery,
        incomingPayamakOriginatorQuery = searchQuery,
    )
    LaunchedEffect(shownFilter) { homeViewModel.setFilter(shownFilter) }
    val loadedConversations by homeViewModel.conversations.collectAsState()
    // The user's own messages are not reported.
    val filteredConversations = loadedConversations.orEmpty()
        .filter { !reportController.isActive || !it.lastPayamak.pp.payamak.isOutgoing }

	val spacing = MaterialTheme.spacing

    // A conversation that becomes the newest is shown when the list was at its top. The list keeps
    // its first visible row in place, so that row is now the second one.
    val newestKey = filteredConversations.firstOrNull()?.key
    LaunchedEffect(newestKey) {
        val state = homeViewModel.listState
        if (state.firstVisibleItemIndex <= 1 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0)
    }

    val reportMessageIds = filteredConversations.map { it.lastPayamak.pp.id }
    LaunchedEffect(reportMessageIds) { reportController.loadSavedReports(reportMessageIds) }

    val reportCandidates = filteredConversations.map { it.reportCandidate() }
    ConversationReportDialog(reportController, reportCandidates.takeIf { loadedConversations != null })
    DeleteDialog(deleteController) { deleteController.delete() > 0 }

    PaxScaffold(
        title = when {
            deleteController.isActive -> stringResource(R.string.delete_mode_title)
            reportController.isActive -> stringResource(R.string.report_mode_title)
            else -> stringResource(R.string.app_title_full)
        },
        modifier = modifier,
        topBarHeader = {
            Column {
                if (deleteController.isActive) {
                    DeleteTopBar(deleteController, filteredConversations.map { it.key })
                } else if (reportController.isActive) {
                    ConversationReportTopBar(reportController, reportCandidates)
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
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
                            }
                        },
                        title = {
                            Text(
                                text = stringResource(
                                    if (showOthers) R.string.spams else R.string.app_title_full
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
                                        imageVector = Icons.Outlined.Report,
                                        contentDescription = stringResource(R.string.spams)
                                    )
                                }
                                Box {
                                    IconButton(onClick = { showHomeMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = stringResource(R.string.conversation_menu_more)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showHomeMenu,
                                        onDismissRequest = { showHomeMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.profile_settings_title),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Settings,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                showHomeMenu = false
                                                onOpenSettings()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.ranked_origins_title),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.ManageAccounts,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                showHomeMenu = false
                                                onOpenRankedOrigins()
                                            }
                                        )
                                        if (onOpenLab != null) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = stringResource(R.string.lab_title),
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Science,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                onClick = {
                                                    showHomeMenu = false
                                                    onOpenLab()
                                                }
                                            )
                                        }
                                    }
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
                                        if (canDelete) DropdownMenuItem(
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
                                                if (filteredConversations.isEmpty()) {
                                                    Toast.makeText(context, emptyMessagesMessage, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    deleteController.start()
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
                                                    imageVector = ReportIcon,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            },
                                            onClick = {
                                                showSpamMenu = false
                                                if (filteredConversations.isEmpty()) {
                                                    Toast.makeText(context, emptyMessagesMessage, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    reportController.start()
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

                    val running = storeState as? SyncState.Running
                    if (running != null && running.total > 0) {
                        LinearProgressIndicator(
                            progress = { running.processed.toFloat() / running.total },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium)
                        )
                        // Nothing to show yet: the messages are waiting for this run to classify them.
                        if (filteredConversations.isEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.processing_messages, running.processed, running.total
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (!reportController.isActive && !deleteController.isActive && !isSearchActive) {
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
        if (filteredConversations.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                if (loadedConversations == null || storeState is SyncState.Running) {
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
            ConversationInfiniteList(
                conversations = filteredConversations,
                // Every stored conversation is already in the list.
                onLoadMore = {},
                onConversationClicked = { conversation ->
                    homeViewModel.markRead(conversation)
                    navController.navigate(
                        ConversationRoute(
                            key = conversation.key,
                            title = conversation.origin.displayable()
                        )
                    )
                },
                paddings = padding,
                listState = homeViewModel.listState,
                // Leave room at the end so the compose button doesn't cover the last message.
                bottomContentPadding = 88.dp,
                isLoading = false,
                isReportMode = reportController.isActive,
                isSelectionMode = deleteController.isActive,
                selectedKeys = if (deleteController.isActive) {
                    deleteController.selectedKeys.keys
                } else {
                    reportController.selectedKeys.keys
                },
                onConversationLongClicked = { conversation ->
                    when {
                        deleteController.isActive ->
                            deleteController.setSelected(conversation.key, conversation.key !in deleteController.selectedKeys)
                        reportController.isActive ->
                            reportController.setSelected(conversation.key, conversation.key !in reportController.selectedKeys)
                        canDelete -> deleteController.start(conversation.key)
                    }
                },
                onConversationDoubleClicked = { conversation -> reportController.start(conversation.key) },
                onConversationSelectToggle = { key, isChecked ->
                    if (deleteController.isActive) {
                        deleteController.setSelected(key, isChecked)
                    } else {
                        reportController.setSelected(key, isChecked)
                    }
                },
                userOpinions = reportController.opinions,
                onUserOpinionChanged = { id, opinion ->
                    reportController.opinions[id] = opinion
                    filteredConversations.firstOrNull { it.lastPayamak.pp.id == id }
                        ?.let { reportController.setSelected(it.key, true) }
                },
                userComments = reportController.comments,
                onUserCommentChanged = { id, comment ->
                    reportController.comments[id] = comment
                    if (comment.isNotBlank()) {
                        filteredConversations.firstOrNull { it.lastPayamak.pp.id == id }
                            ?.let { reportController.setSelected(it.key, true) }
                    }
                },
                reportedPayamakIds = reportController.reportedPayamakIds.keys,
            )
        }
    }
}
