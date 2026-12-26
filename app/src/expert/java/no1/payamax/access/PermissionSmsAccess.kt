package no1.payamax.access

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import no1.payamax.R
import no1.payamax.composables.OnboardingHeroIcon
import no1.payamax.composables.canShowRationale
import no1.payamax.composables.openAppDetailsSettings
import no1.payamax.theme.spacing
import no1.payamax.utils.DefaultSmsHelper

/**
 * PaX works beside the default SMS app and never asks to become it: it only needs the permissions to
 * read and receive SMS. The one to send is asked for when the first message is sent.
 */
object PermissionSmsAccess : SmsAccess {
    private val PERMISSIONS = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    private fun firstMissing(context: Context): String? = PERMISSIONS.firstOrNull {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

    override fun isGranted(context: Context): Boolean = firstMissing(context) == null

    /** The user may still have made PaX the default SMS app in Android's settings. */
    override fun canChangeMessages(context: Context): Boolean = DefaultSmsHelper.isDefaultSmsApp(context)

    /** Asks for one permission at a time, the next one only once the one before it is granted. */
    @Composable
    override fun rememberRequest(onAnswered: () -> Unit): SmsAccessRequest {
        val context = LocalContext.current
        val currentOnAnswered by rememberUpdatedState(onAnswered)
        var needsSettings by remember { mutableStateOf(false) }
        // Asks for the next permission itself, so it has to be reachable from its own callback.
        val launcher = remember { arrayOfNulls<ManagedActivityResultLauncher<String, Boolean>>(1) }
        launcher[0] = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val missing = firstMissing(context)
            // Once Android stops showing its dialog, only the app's settings can grant it.
            needsSettings = !granted && missing != null && !canShowRationale(context, missing)
            if (granted && missing != null) launcher[0]?.launch(missing) else currentOnAnswered()
        }
        val label = stringResource(
            if (needsSettings) R.string.onboarding_open_app_settings else R.string.sms_permission_action
        )
        return SmsAccessRequest(label) {
            val missing = firstMissing(context)
            when {
                missing == null -> currentOnAnswered()
                needsSettings -> openAppDetailsSettings(context)
                else -> launcher[0]?.launch(missing)
            }
        }
    }

    @Composable
    override fun RequiredMessage(onGranted: () -> Unit) {
        val context = LocalContext.current
        val request = rememberRequest { if (isGranted(context)) onGranted() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Sms,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = stringResource(R.string.sms_permission_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.sms_permission_text),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = request.launch,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = request.label,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }

    @Composable
    override fun OnboardingPage(isGranted: Boolean, haloScale: Float, parallaxProvider: () -> Float) {
        val spacing = MaterialTheme.spacing

        OnboardingHeroIcon(
            icon = Icons.Default.Sms,
            isGranted = isGranted,
            haloScale = haloScale,
            parallaxProvider = parallaxProvider
        )
        Spacer(modifier = Modifier.height(spacing.medium + 4.dp))
        Text(
            text = stringResource(R.string.sms_permission_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(spacing.small))
        Text(
            text = stringResource(if (isGranted) R.string.sms_permission_granted else R.string.sms_permission_text),
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp),
            color = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
