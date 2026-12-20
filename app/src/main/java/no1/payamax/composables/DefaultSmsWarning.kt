package no1.payamax.composables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import no1.payamax.R
import no1.payamax.cleanCompose.core.presentation.ui.theme.spacing

/**
 * What to know before making PayamaX the default SMS app; shown wherever the app asks for that.
 * Android lets only certified apps use RCS, and a number that stays registered for it makes other
 * phones keep sending RCS messages, which then fail. MMS is not received yet either.
 */
@Composable
fun DefaultSmsWarning(modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                Text(
                    text = stringResource(R.string.default_sms_warning_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = stringResource(R.string.default_sms_warning_rcs),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = stringResource(R.string.default_sms_warning_mms),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
