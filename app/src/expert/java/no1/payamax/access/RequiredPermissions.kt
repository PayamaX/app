package no1.payamax.access

/**
 * What PaX needs from the user in expert, which is never the default SMS app. Onboarding and
 * EnsurePermissions follow [all], in its order.
 */
object RequiredPermissions {
    /** What gives PaX the payamaks. It comes first, as PaX is of no use without them. */
    val payamakAccess = AppPermission.Payamaks

    val all = listOf(payamakAccess, AppPermission.Contacts, AppPermission.Phone)

    /** Whether payamaks can be deleted and marked as read on the phone, which only the default SMS app may do. */
    const val canChangePayamaks = false
}
