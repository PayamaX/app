package no1.payamax.composables

import no1.payamax.model.BodyMatcher
import android.content.ContentResolver
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import no1.payamax.cleanCompose.core.presentation.ui.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.model.PayamakThread
import no1.payamax.services.SmsNotificationManager
import no1.payamax.utils.DefaultSmsHelper
import no1.payamax.utils.SmsDeleteHelper
import no1.payamax.utils.SmsDeleteResult

/**
 * The selection of delete mode and the state of its confirmation; [DeleteTopBar] and [DeleteDialog]
 * are its UI. [K] identifies what is deleted.
 */
open class DeleteController<K : Any> {
    var isActive by mutableStateOf(false)
        private set
    val selectedKeys = mutableStateMapOf<K, Boolean>()

    var isConfirming by mutableStateOf(false)
    var isDeleting by mutableStateOf(false)
        private set

    /** Whether the confirmation is about all spam instead of the selection. */
    var deletesAll by mutableStateOf(false)
        private set

    /** Starts delete mode, with [key] selected if given. */
    fun start(key: K? = null) {
        isActive = true
        selectOnly(listOfNotNull(key))
    }

    fun stop() {
        isActive = false
        selectedKeys.clear()
    }

    fun setSelected(key: K, selected: Boolean) {
        if (selected) selectedKeys[key] = true else selectedKeys.remove(key)
    }

    fun selectOnly(keys: List<K>) {
        selectedKeys.clear()
        keys.forEach { selectedKeys[it] = true }
    }

    fun confirm(deleteAll: Boolean) {
        deletesAll = deleteAll
        isConfirming = true
    }

    /** Carries out the confirmed deletion with [action], which returns whether it deleted anything. */
    suspend fun runDeletion(action: suspend () -> Boolean): Boolean {
        isDeleting = true
        try {
            val deleted = action()
            if (deleted) stop()
            return deleted
        } finally {
            isDeleting = false
            isConfirming = false
        }
    }
}

/** Deletes whole conversations, selected by their thread key. */
class ThreadDeleteController(
    private val contentResolver: ContentResolver,
    private val detector: PayamakUsabilityProcessorContract,
) : DeleteController<String>() {

    /** Deletes what was confirmed; the result has no messages if it failed. */
    suspend fun delete(
        loadedThreads: List<PayamakThread>,
        searchQuery: String,
        bodies: BodyMatcher = BodyMatcher.inMemory(searchQuery),
    ): SmsDeleteResult =
        if (deletesAll) {
            SmsDeleteHelper.deleteAllThreadsInCategory(
                contentResolver = contentResolver,
                loadedThreads = loadedThreads,
                targetTypes = listOf(PayamakUsabilityClass.Spam, PayamakUsabilityClass.Unknown),
                searchQuery = searchQuery,
                bodies = bodies,
                engine = detector
            )
        } else {
            SmsDeleteHelper.deleteSelectedThreads(
                contentResolver = contentResolver,
                threadsToDelete = loadedThreads.filter { it.key in selectedKeys }
            )
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <K : Any> DeleteTopBar(controller: DeleteController<K>, visibleKeys: List<K>) {
    val context = LocalContext.current
    val noSelectionMessage = stringResource(R.string.delete_no_selection_toast)
    val allSelected = visibleKeys.isNotEmpty() && controller.selectedKeys.size == visibleKeys.size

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
                    text = stringResource(R.string.delete_mode_selected_count, controller.selectedKeys.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        actions = {
            IconButton(onClick = {
                controller.selectOnly(if (allSelected) emptyList() else visibleKeys)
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
                    controller.confirm(deleteAll = false)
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
}

@Composable
fun ThreadDeleteDialog(
    controller: ThreadDeleteController,
    threads: List<PayamakThread>,
    searchQuery: String,
    bodies: BodyMatcher = BodyMatcher.inMemory(searchQuery),
    onDeleted: (SmsDeleteResult) -> Unit,
) {
    DeleteDialog(controller) {
        val result = controller.delete(threads.toList(), searchQuery, bodies)
        val deleted = result.deletedSmsCount > 0
        if (deleted) onDeleted(result)
        deleted
    }
}

/**
 * Asks for confirmation and runs [onDelete], which returns whether it deleted anything. Only the
 * default SMS app may delete messages, so the role is requested first if needed. Keep this in the
 * composition even while nothing is being confirmed: the answer to that request arrives here.
 */
@Composable
fun DeleteDialog(controller: DeleteController<*>, onDelete: suspend () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spacing = MaterialTheme.spacing
    val successMessage = stringResource(R.string.delete_success_toast)
    val failedMessage = stringResource(R.string.delete_failed_toast)
    val requiresDefaultSmsMessage = stringResource(R.string.delete_requires_default_sms_toast)

    fun delete() {
        scope.launch {
            val deleted = controller.runDeletion(onDelete)
            Toast.makeText(context, if (deleted) successMessage else failedMessage, Toast.LENGTH_SHORT).show()
        }
    }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (DefaultSmsHelper.isDefaultSmsApp(context)) {
            SmsNotificationManager.ensureChannel(context)
            delete()
        } else {
            Toast.makeText(context, requiresDefaultSmsMessage, Toast.LENGTH_LONG).show()
        }
    }

    fun requestDefaultSmsApp() {
        val launched = try {
            DefaultSmsHelper.createRequestDefaultSmsIntent(context)?.let { defaultSmsLauncher.launch(it) } != null
        } catch (_: Exception) {
            false
        }
        if (!launched) Toast.makeText(context, requiresDefaultSmsMessage, Toast.LENGTH_LONG).show()
    }

    if (controller.isConfirming) {
        val currentLayoutDirection = LocalLayoutDirection.current
        val currentContext = LocalContext.current
        val currentConfiguration = LocalConfiguration.current

        AlertDialog(
            onDismissRequest = {
                if (!controller.isDeleting) controller.isConfirming = false
            },
            icon = {
                Icon(
                    imageVector = if (controller.deletesAll) Icons.Default.DeleteSweep else Icons.Default.Delete,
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Text(
                            text = if (controller.deletesAll) {
                                stringResource(R.string.delete_all_confirm_desc)
                            } else {
                                stringResource(R.string.delete_selected_confirm_desc, controller.selectedKeys.size)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!DefaultSmsHelper.isDefaultSmsApp(context)) {
                            // Confirming asks to become the default app first.
                            Text(
                                text = stringResource(R.string.delete_requires_default_sms_toast),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            DefaultSmsWarning()
                        }
                        if (controller.isDeleting) {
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
                            if (DefaultSmsHelper.isDefaultSmsApp(context)) {
                                delete()
                            } else {
                                controller.isConfirming = false
                                requestDefaultSmsApp()
                            }
                        },
                        enabled = !controller.isDeleting,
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
                        onClick = { controller.isConfirming = false },
                        enabled = !controller.isDeleting
                    ) {
                        Text(stringResource(R.string.action_no))
                    }
                }
            }
        )
    }
}
