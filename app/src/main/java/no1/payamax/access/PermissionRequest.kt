package no1.payamax.access

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import no1.payamax.composables.canShowRationale
import no1.payamax.composables.openAppDetailsSettings
import no1.payamax.utils.DefaultPayamakAppHelper

/** Asks for a permission with [launch], which opens the app's settings if it [needsSettings]. */
class PermissionRequest(val needsSettings: Boolean, val launch: () -> Unit)

/** [onAnswered] is called once the user has answered Android's dialog, whatever the answer. */
@Composable
fun rememberPermissionRequest(permission: AppPermission, onAnswered: () -> Unit): PermissionRequest = key(permission) {
    if (permission == AppPermission.DefaultPayamakApp) rememberDefaultPayamakAppRequest(onAnswered)
    else rememberManifestPermissionsRequest(permission, onAnswered)
}

@Composable
private fun rememberDefaultPayamakAppRequest(onAnswered: () -> Unit): PermissionRequest {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onAnswered() }
    return PermissionRequest(needsSettings = false) {
        DefaultPayamakAppHelper.createRequestDefaultPayamakAppIntent(context)?.let {
            try {
                launcher.launch(it)
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
private fun rememberManifestPermissionsRequest(permission: AppPermission, onAnswered: () -> Unit): PermissionRequest {
    val context = LocalContext.current
    var answeredCount by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        answeredCount += 1
        onAnswered()
    }
    // Once Android stops showing its dialog, only the app's settings can grant it.
    val needsSettings = answeredCount > 0 &&
        !permission.isGranted(context) &&
        permission.manifestPermissions.none { canShowRationale(context, it) }
    return PermissionRequest(needsSettings) {
        if (needsSettings) openAppDetailsSettings(context)
        else launcher.launch(arrayOf(*permission.manifestPermissions))
    }
}
