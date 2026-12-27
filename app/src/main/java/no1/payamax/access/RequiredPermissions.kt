package no1.payamax.access

/**
 * What PaX needs from the user as the default SMS app. Onboarding and EnsurePermissions follow [all], in
 * its order. Get it from Koin, as expert overrides it.
 */
open class RequiredPermissions {
    /** What gives PaX the payamaks. It comes first, as PaX is of no use without them. */
    open val payamakAccess = AppPermission.DefaultPayamakApp

    val all get() = listOf(payamakAccess, AppPermission.Contacts, AppPermission.Phone)

    /** Whether payamaks can be deleted and marked as read on the phone, which only the default SMS app may do. */
    open val canChangePayamaks = true
}
