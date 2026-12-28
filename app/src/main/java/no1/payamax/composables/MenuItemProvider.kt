package no1.payamax.composables

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavController
import no1.payamax.R
import no1.payamax.cleanCompose.core.presentation.helper.AppRoute

class MenuItem(
    @param:StringRes val title: Int,
    val icon: ImageVector,
    val open: (Context, NavController) -> Unit,
)

/** The items of the home screen's menu. A build type with more of them binds its own provider. */
interface MenuItemProvider {
    val items: List<MenuItem>
}

/** The items every build has. */
class CommonMenuItemProvider : MenuItemProvider {
    override val items = listOf(
        MenuItem(R.string.profile_settings_title, Icons.Outlined.Settings) { _, navController ->
            navController.navigate(AppRoute.SettingsRoute)
        },
        MenuItem(R.string.ranked_origins_title, Icons.Outlined.ManageAccounts) { _, navController ->
            navController.navigate(AppRoute.RankedOriginsRoute)
        },
    )
}
