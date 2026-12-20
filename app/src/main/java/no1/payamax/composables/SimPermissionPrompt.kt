package no1.payamax.composables

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import no1.payamax.R
import no1.payamax.utils.UserPreferences
import org.koin.java.KoinJavaComponent

/** What PaX asks for to learn each SIM's own number and the name given to it in the phone's settings. */
val SIM_PERMISSIONS = arrayOf(Manifest.permission.READ_PHONE_NUMBERS, Manifest.permission.READ_PHONE_STATE)

/**
 * Asks once, after explaining why, for [SIM_PERMISSIONS]; [onGranted] runs when Android grants
 * them. Not shown again whatever the answer, nor when they are already granted.
 */
@Composable
fun AskForSimNumbersOnce(onGranted: () -> Unit) {
    val context = LocalContext.current
    val userPreferences = remember { KoinJavaComponent.get<UserPreferences>(UserPreferences::class.java) }
    var show by remember {
        val granted = SIM_PERMISSIONS.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        mutableStateOf(!granted && !userPreferences.wasSimPermissionAsked())
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        if (results.values.any { it }) onGranted()
    }
    if (!show) return

    fun close() {
        show = false
        userPreferences.setSimPermissionAsked()
    }
    AlertDialog(
        onDismissRequest = { close() },
        icon = { Icon(Icons.Default.SimCard, contentDescription = null) },
        title = { Text(stringResource(R.string.sim_permission_title)) },
        text = { Text(stringResource(R.string.sim_permission_text)) },
        confirmButton = {
            TextButton(onClick = {
                close()
                launcher.launch(SIM_PERMISSIONS)
            }) { Text(stringResource(R.string.sim_permission_allow)) }
        },
        dismissButton = {
            TextButton(onClick = { close() }) { Text(stringResource(R.string.sim_permission_not_now)) }
        }
    )
}
