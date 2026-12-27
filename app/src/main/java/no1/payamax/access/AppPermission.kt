package no1.payamax.access

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import no1.payamax.utils.DefaultPayamakAppHelper

/**
 * Something the user is asked to allow. [manifestPermissions] are what Android's dialog asks for;
 * being the default SMS app is a role instead, so it has none.
 */
enum class AppPermission(vararg val manifestPermissions: String) {
    DefaultPayamakApp,
    Payamaks(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS),
    Contacts(Manifest.permission.READ_CONTACTS),
    Phone(Manifest.permission.READ_PHONE_NUMBERS, Manifest.permission.READ_PHONE_STATE);

    fun isGranted(context: Context): Boolean = when (this) {
        DefaultPayamakApp -> DefaultPayamakAppHelper.isDefaultPayamakApp(context)
        else -> manifestPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }
}
