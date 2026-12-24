package no1.payamax.composables

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.services.SmsNotificationManager
import no1.payamax.utils.DefaultSmsHelper
import no1.payamax.utils.NotificationPermissionHelper
import no1.payamax.utils.NotificationPermissionSession
import org.koin.java.KoinJavaComponent

/**
 * Shows [content] only while PaX is the default SMS app, which is what lets it read and send SMS:
 * otherwise it asks to become it again. It never asks for the SMS permissions on their own.
 * Contacts and phone (SIM) access are required too; notifications can be skipped.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun EnsurePermissions(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isDefaultSmsApp by remember { mutableStateOf(DefaultSmsHelper.isDefaultSmsApp(context)) }

    val permissionState = rememberMultiplePermissionsState(
        listOf(android.Manifest.permission.READ_CONTACTS)
    )

    var simAnsweredCount by remember { mutableIntStateOf(0) }
    val simPermissionState = rememberMultiplePermissionsState(SIM_PERMISSIONS.toList()) { results ->
        simAnsweredCount += 1
        if (results.values.all { it }) {
            // Messages read before the permission get their SIM's name and number now.
            KoinJavaComponent.get<PayamakStoreContract>(PayamakStoreContract::class.java).refreshSims()
        }
    }

    var hasNotificationPermission by remember {
        mutableStateOf(NotificationPermissionHelper.hasNotificationPermission(context))
    }
    var skippedNotificationForSession by remember {
        mutableStateOf(NotificationPermissionSession.skippedForSession)
    }

    // Re-check notification permission whenever returning to the app (e.g. from OS Settings)
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Another app may have been made the default SMS app meanwhile.
                isDefaultSmsApp = DefaultSmsHelper.isDefaultSmsApp(context)
                hasNotificationPermission = NotificationPermissionHelper.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (!isDefaultSmsApp) {
        DefaultPayamakAppIsNeeded(onBecameDefault = {
            isDefaultSmsApp = true
            SmsNotificationManager.ensureChannel(context)
        })
        return
    }

    for (ps in permissionState.permissions) {
        if (!ps.status.isGranted) {
            ReadContactsPermissionMessage(ps)
            return
        }
    }

    if (!simPermissionState.allPermissionsGranted) {
        SimPermissionRequiredMessage(simPermissionState, simAnsweredCount)
        return
    }

    if (!hasNotificationPermission && !skippedNotificationForSession) {
        NotificationPermissionMessage(
            onPermissionResult = {
                hasNotificationPermission = NotificationPermissionHelper.hasNotificationPermission(context)
            },
            onSkipForSession = {
                NotificationPermissionSession.skippedForSession = true
                skippedNotificationForSession = true
            }
        )
        return
    }

    content()
}
