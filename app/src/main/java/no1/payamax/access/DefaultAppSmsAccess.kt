package no1.payamax.access

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import no1.payamax.R
import no1.payamax.composables.DefaultPayamakAppIsNeeded
import no1.payamax.composables.DefaultSmsOnboardingPage
import no1.payamax.utils.DefaultSmsHelper

/** PaX reads and sends SMS only as the default SMS app, and never asks for the SMS permissions on their own. */
object DefaultAppSmsAccess : SmsAccess {
    override fun isGranted(context: Context): Boolean = DefaultSmsHelper.isDefaultSmsApp(context)

    override fun canChangeMessages(context: Context): Boolean = true

    @Composable
    override fun rememberRequest(onAnswered: () -> Unit): SmsAccessRequest {
        val context = LocalContext.current
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onAnswered() }
        return SmsAccessRequest(stringResource(R.string.onboarding_default_action)) {
            DefaultSmsHelper.createRequestDefaultSmsIntent(context)?.let {
                try {
                    launcher.launch(it)
                } catch (_: Exception) {
                }
            }
        }
    }

    @Composable
    override fun RequiredMessage(onGranted: () -> Unit) = DefaultPayamakAppIsNeeded(onGranted)

    @Composable
    override fun OnboardingPage(isGranted: Boolean, haloScale: Float, parallaxProvider: () -> Float) =
        DefaultSmsOnboardingPage(isGranted, haloScale, parallaxProvider)
}
