package no1.payamax.composables

import android.content.ContentResolver
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import no1.payamax.model.BodyMatcher
import androidx.lifecycle.repeatOnLifecycle
import no1.payamax.utils.smsChanges
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import no1.payamax.R
import no1.payamax.cleanCompose.core.presentation.helper.AppRoute.ThreadConversationRoute
import no1.payamax.cleanCompose.core.presentation.ui.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.modules.payamak.PayamakStoreService
import no1.payamax.modules.payamak.SyncState
import no1.payamax.vm.HomeListViewModel
import org.koin.java.KoinJavaComponent.inject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilteredPayamaksComposable(
    homeList: HomeListViewModel,
    payamakStore: PayamakStoreService,
    deleteController: ThreadDeleteController,
    reportController: ThreadReportController,
    contentResolver: ContentResolver,
    navController: NavHostController,
    types: List<PayamakUsabilityClass>,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onOpenRankedOrigins: () -> Unit = {},
) {
    val context = LocalContext.current
    val emptyMessagesMessage = stringResource(R.string.empty_messages)

    // List state lives in a ViewModel so returning from a conversation keeps the loaded threads
    // and the scroll position instead of rebuilding the list from the top.
    val threads = homeList.threads

    val userPreferences by inject<no1.payamax.utils.UserPreferences>(no1.payamax.utils.UserPreferences::class.java)

    var searchQuery by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    var showDefaultSmsPrompt by remember { mutableStateOf(false) }

    var showSpamMenu by remember { mutableStateOf(false) }
    var showHomeMenu by remember { mutableStateOf(false) }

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

    // Refresh whenever this screen is resumed (e.g. after the user re-classified a sender in a
    // conversation, or new messages arrived).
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
    val storeState by payamakStore.syncState.collectAsState()
    LaunchedEffect(resumeCount) {
        if (resumeCount > 1) homeList.onReturned(contentResolver)
    }
    // Show messages that arrive, are sent or are deleted while the list is open.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            contentResolver.smsChanges().collect { homeList.onMessagesChanged(contentResolver) }
        }
    }

    // Intercept back button when in report or delete mode
    BackHandler(enabled = reportController.isActive || deleteController.isActive) {
        deleteController.stop()
        reportController.stop()
    }

    // The first page shows only important & usable messages; everything else (spam & unknown)
    // lives behind the "other messages" icon next to search.
    var showOthers by rememberSaveable { mutableStateOf(types.contains(PayamakUsabilityClass.Spam)) }

    BackHandler(enabled = showOthers && !reportController.isActive && !deleteController.isActive) {
        showOthers = false
    }

    val activeTypes = if (showOthers) {
        listOf(PayamakUsabilityClass.Spam, PayamakUsabilityClass.Unknown)
    } else {
        listOf(PayamakUsabilityClass.Important, PayamakUsabilityClass.Usable)
    }

    // Message bodies are searched in the stored, normalized queryable text; until that answer
    // arrives for the current query, they are compared in memory the same way.
    val verdictRevision by payamakStore.verdictRevision.collectAsState()
    var storedSearch by remember { mutableStateOf<Pair<String, BodyMatcher>?>(null) }
    LaunchedEffect(searchQuery, verdictRevision) {
        storedSearch = if (searchQuery.isEmpty()) null else searchQuery to payamakStore.searchBodies(searchQuery)
    }
    val bodies = storedSearch?.takeIf { it.first == searchQuery }?.second ?: BodyMatcher.inMemory(searchQuery)

    val filteredThreads by remember(threads.size, showOthers, searchQuery, bodies) {
        derivedStateOf {
            threads.filter { thread ->
                activeTypes.contains(thread.latestMessage.pp.activeUsabilityClass) &&
                        thread.matchesSearch(searchQuery, bodies)
            }
        }
    }

    val spacing = MaterialTheme.spacing

    // Fill the page: most loaded conversations may belong to the other category.
    LaunchedEffect(showOthers, threads.size, homeList.cursorOffset, homeList.pendingCount, homeList.isLoadingMore) {
        if (filteredThreads.size < 10) homeList.loadNextBatch(contentResolver, activeTypes)
    }

    val reportMessageIds = threads.map { it.latestMessage.pp.id }
    LaunchedEffect(reportMessageIds) { reportController.loadSavedReports(reportMessageIds) }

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
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.default_sms_dialog_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        DefaultSmsWarning()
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

    ThreadReportDialog(reportController, threads)
    ThreadDeleteDialog(
        controller = deleteController,
        threads = threads,
        searchQuery = searchQuery,
        bodies = bodies,
        onDeleted = { homeList.removeDeleted(it.deletedThreadKeys, it.deletedRawAddresses) }
    )

    PayamaxScaffold(
        title = when {
            deleteController.isActive -> stringResource(R.string.delete_mode_title)
            reportController.isActive -> stringResource(R.string.report_mode_title)
            else -> stringResource(R.string.app_title_full)
        },
        modifier = modifier,
        topBarHeader = {
            Column {
                if (deleteController.isActive) {
                    DeleteTopBar(deleteController, filteredThreads.map { it.key })
                } else if (reportController.isActive) {
                    ThreadReportTopBar(reportController, filteredThreads)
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
                                                if (filteredThreads.isEmpty()) {
                                                    Toast.makeText(context, emptyMessagesMessage, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    reportController.start()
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
                                                if (filteredThreads.isEmpty() && !homeList.hasMoreToLoad) {
                                                    Toast.makeText(context, emptyMessagesMessage, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    deleteController.confirm(deleteAll = true)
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
                        // Loaded conversations are waiting for this run to classify them.
                        if (homeList.pendingCount > 0) {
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
        if (filteredThreads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                if (homeList.isLoadingMore || homeList.pendingCount > 0) {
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
                onLoadMore = { homeList.loadNextBatch(contentResolver, activeTypes) },
                onThreadClicked = { thread ->
                    homeList.markRead(thread.key)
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
                isLoading = homeList.isLoadingMore || homeList.pendingCount > 0,
                isReportMode = reportController.isActive,
                isSelectionMode = deleteController.isActive,
                selectedKeys = if (deleteController.isActive) {
                    deleteController.selectedKeys.keys
                } else {
                    reportController.selectedKeys.keys
                },
                onThreadLongClicked = { thread ->
                    when {
                        deleteController.isActive ->
                            deleteController.setSelected(thread.key, thread.key !in deleteController.selectedKeys)
                        reportController.isActive ->
                            reportController.setSelected(thread.key, thread.key !in reportController.selectedKeys)
                        else -> deleteController.start(thread.key)
                    }
                },
                onThreadDoubleClicked = { thread -> reportController.start(thread.key) },
                onThreadSelectToggle = { key, isChecked ->
                    if (deleteController.isActive) {
                        deleteController.setSelected(key, isChecked)
                    } else {
                        reportController.setSelected(key, isChecked)
                    }
                },
                userOpinions = reportController.opinions,
                onUserOpinionChanged = { id, opinion ->
                    reportController.opinions[id] = opinion
                    threads.firstOrNull { it.latestMessage.pp.id == id }
                        ?.let { reportController.setSelected(it.key, true) }
                },
                userComments = reportController.comments,
                onUserCommentChanged = { id, comment ->
                    reportController.comments[id] = comment
                    if (comment.isNotBlank()) {
                        threads.firstOrNull { it.latestMessage.pp.id == id }
                            ?.let { reportController.setSelected(it.key, true) }
                    }
                },
                reportedPayamakIds = reportController.reportedPayamakIds.keys,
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
