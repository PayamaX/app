package no1.payamax.access

import android.content.Context
import no1.payamax.BuildConfig

/**
 * What this build needs from the user. Onboarding and EnsurePermissions follow [all], in its order.
 * The builds differ in one thing: PaX must be the default SMS app, except in expert, where it can't be
 * and asks for the payamak permissions instead.
 */
class RequiredPermissions(mustBeDefaultSmsApp: Boolean) {
    /** What gives PaX the payamaks. It comes first, as PaX is of no use without them. */
    val payamakAccess: AppPermission =
        if (mustBeDefaultSmsApp) AppPermission.DefaultSmsApp else AppPermission.Payamaks

    val all: List<AppPermission> = listOf(payamakAccess, AppPermission.Contacts, AppPermission.Phone)

    /** Whether payamaks can be deleted and marked as read on the phone, which only the default SMS app may do. */
    val canChangePayamaks: Boolean = mustBeDefaultSmsApp

    fun hasPayamakAccess(context: Context): Boolean = payamakAccess.isGranted(context)
}

val requiredPermissions = RequiredPermissions(BuildConfig.MUST_BE_DEFAULT_SMS_APP)
