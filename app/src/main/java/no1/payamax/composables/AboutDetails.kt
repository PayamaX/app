package no1.payamax.composables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import kotlinx.coroutines.flow.map
import no1.payamax.BuildConfig
import no1.payamax.R
import no1.payamax.enums.OriginRankSource
import no1.payamax.modules.rankedorigin.RankedOriginContract
import no1.payamax.theme.spacing
import no1.payamax.utils.AppStore
import no1.payamax.utils.CalendarType
import no1.payamax.utils.installerPackageOf
import no1.payamax.utils.localizedDigits
import no1.payamax.utils.toFormattedTimeString
import org.koin.java.KoinJavaComponent

/** The exact package name, version and origin of the installed build, selectable so they can be copied. */
@Composable
fun AppIdentity() {
    val context = LocalContext.current
    val installer = remember(context) { installerPackageOf(context) }
    // Identifiers, so they read left to right with English digits in either app language.
    val style = MaterialTheme.typography.bodySmall.copy(
        textDirection = TextDirection.Ltr,
        fontFamily = FontFamily.SansSerif,
    )
    AboutDetails(stringResource(R.string.about_identity_title)) {
        AboutDetail(stringResource(R.string.about_package_name), context.packageName, style)
        AboutDetail(
            stringResource(R.string.about_version),
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            style,
        )
        val installedFrom = stringResource(R.string.about_installed_from)
        when (AppStore.fromInstaller(installer)) {
            AppStore.GooglePlay -> AboutDetail(installedFrom, stringResource(R.string.store_google_play))
            AppStore.CafeBazaar -> AboutDetail(installedFrom, stringResource(R.string.store_bazaar))
            // Another store or an installer app is shown by its package; adb leaves none.
            null -> if (installer != null) {
                AboutDetail(installedFrom, installer, style)
            } else {
                AboutDetail(installedFrom, stringResource(R.string.about_installed_from_unknown))
            }
        }
    }
}

/** How many senders the user and PayamaX ranked, and when PayamaX's rankings were last updated. */
@Composable
fun RankedOriginsSummary(calendarType: CalendarType) {
    val repo = remember { KoinJavaComponent.get<RankedOriginContract>(RankedOriginContract::class.java) }
    val byUser by remember { repo.countFlow(OriginRankSource.User) }.collectAsState(initial = null)
    val byPax by remember { repo.countFlow(OriginRankSource.PayamaX) }.collectAsState(initial = null)
    val lastUpdate by remember { repo.lastSyncedFlow().map { it?.toEpochMilli() } }.collectAsState(initial = null)
    val language = currentAppLanguage()

    AboutDetails(stringResource(R.string.about_ranked_title)) {
        AboutDetail(
            stringResource(R.string.about_ranked_by_user),
            byUser?.toString().orEmpty().localizedDigits(language),
        )
        AboutDetail(
            stringResource(R.string.about_ranked_by_pax),
            byPax?.toString().orEmpty().localizedDigits(language),
        )
        AboutDetail(
            stringResource(R.string.about_ranked_last_update),
            lastUpdate?.let {
                stringResource(
                    R.string.about_ranked_last_update_value,
                    formattedDateString(it, calendarType),
                    it.toFormattedTimeString(language),
                )
            } ?: stringResource(R.string.about_ranked_never_updated),
        )
    }
}

@Composable
private fun AboutDetails(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)) {
        Text(text = title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        content()
    }
}

/** A label with its value at the other end of the row. */
@Composable
private fun AboutDetail(label: String, value: String, valueStyle: TextStyle = MaterialTheme.typography.bodySmall) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Aligned by the box: TextAlign.End would follow the direction of the value, not of the screen.
        Box(contentAlignment = Alignment.CenterEnd, modifier = Modifier.weight(1f)) {
            SelectionContainer { Text(text = value, style = valueStyle) }
        }
    }
}
