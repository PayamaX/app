package no1.payamax.access

import android.content.Context
import androidx.compose.runtime.Composable

/**
 * How PaX gets to read and receive SMS. Each build type chooses one in its own `BuildSmsAccess.kt`:
 * debug and release use [DefaultAppSmsAccess]; expert has its own, which only needs the permissions.
 */
interface SmsAccess {
    fun isGranted(context: Context): Boolean

    /**
     * Whether messages can be deleted and marked as read in Android's own store, which only the
     * default SMS app may do; asking to become it counts, as PaX then does that first.
     */
    fun canChangeMessages(context: Context): Boolean

    /** Asks for the access. [onAnswered] is called once the user has answered. */
    @Composable
    fun rememberRequest(onAnswered: () -> Unit): SmsAccessRequest

    /** Shown in place of the messages while the access is missing. */
    @Composable
    fun RequiredMessage(onGranted: () -> Unit)

    @Composable
    fun OnboardingPage(isGranted: Boolean, haloScale: Float, parallaxProvider: () -> Float)
}

/** [label] is for the button that calls [launch]. */
class SmsAccessRequest(val label: String, val launch: () -> Unit)
