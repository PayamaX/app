package no1.payamax.composables

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import no1.payamax.R

/** A third-party work bundled with the app, credited in Settings. */
data class ThirdPartyLibrary(
    val name: String,
    @StringRes val usage: Int,
    val authors: String,
    val license: String,
    val url: String,
)

/** Everything third-party that ships inside the app. */
val thirdPartyLibraries = listOf(
    ThirdPartyLibrary(
        name = "Vazirmatn",
        usage = R.string.third_party_usage_vazirmatn,
        authors = "Saber Rastikerdar",
        license = "SIL Open Font License 1.1",
        url = "https://github.com/rastikerdar/vazirmatn",
    ),
    ThirdPartyLibrary(
        name = "Dastkhat",
        usage = R.string.third_party_usage_dastkhat,
        authors = "Dastyar, based on Vazirmatn",
        license = "SIL Open Font License 1.1",
        url = "https://github.com/dastyar-io/dastkhat-font",
    ),
)

/** A card listing [libraries]; tapping one opens its project page. */
@Composable
fun ThirdPartyLibrariesCard(libraries: List<ThirdPartyLibrary> = thirdPartyLibraries) {
    val uriHandler = LocalUriHandler.current
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        libraries.forEachIndexed { index, library ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            // Names, credits and links are in English, so they read left to right in either app language.
            val ltr = MaterialTheme.typography.bodySmall.copy(
                textDirection = TextDirection.Ltr,
                fontFamily = FontFamily.SansSerif,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { uriHandler.openUri(library.url) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = library.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        textDirection = TextDirection.Ltr,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                // The usage is translated, so it follows the app language.
                Text(text = stringResource(library.usage), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
                Text(text = "© ${library.authors} · ${library.license}", style = ltr, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
                Text(text = library.url, style = ltr, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
