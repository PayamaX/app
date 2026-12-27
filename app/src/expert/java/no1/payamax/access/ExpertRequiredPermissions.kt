package no1.payamax.access

/** Expert is never the default SMS app, so it asks for the SMS permissions instead. */
class ExpertRequiredPermissions : RequiredPermissions() {
    override val payamakAccess = AppPermission.Payamaks

    override val canChangePayamaks = false
}
