package no1.payamax.lab

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Science
import no1.payamax.R
import no1.payamax.composables.CommonMenuItemProvider
import no1.payamax.composables.MenuItem
import no1.payamax.composables.MenuItemProvider

/** The common items and the Lab. */
class LabMenuItemProvider : MenuItemProvider {
    override val items = CommonMenuItemProvider().items +
        MenuItem(R.string.lab_title, Icons.Outlined.Science) { context, _ ->
            context.startActivity(Intent(context, LabActivity::class.java))
        }
}
