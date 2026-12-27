package no1.payamax.access

/**
 * What PaX needs from the user as the default SMS app. Onboarding and EnsurePermissions follow [all], in
 * its order.
 *
 * Debug is built with this file too: app/build.gradle.kts adds src/release/java to its sources. Expert has
 * its own.
 */
object RequiredPermissions {
    /** What gives PaX the payamaks. It comes first, as PaX is of no use without them. */
    val payamakAccess = AppPermission.DefaultPayamakApp

    val all = listOf(payamakAccess, AppPermission.Contacts, AppPermission.Phone)

    /** Whether payamaks can be deleted and marked as read on the phone, which only the default SMS app may do. */
    const val canChangePayamaks = true
}
