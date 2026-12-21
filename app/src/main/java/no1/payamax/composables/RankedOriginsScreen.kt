package no1.payamax.composables

import android.content.ContentResolver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import no1.payamax.R
import no1.payamax.cleanCompose.core.presentation.ui.theme.spacing
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.db.RankedOriginEntity
import no1.payamax.modules.rankedorigin.RankedOriginContract
import no1.payamax.modules.rankedorigin.categoryOfUserRank
import no1.payamax.services.RankedOriginProcessor
import no1.payamax.utils.ContactCache
import no1.payamax.utils.isPhoneNumber
import no1.payamax.utils.toEnglishDigits
import org.koin.java.KoinJavaComponent

/** Lists the senders the user ranked themselves, and removes their rankings. */
@Composable
fun RankedOriginsScreen(
    contentResolver: ContentResolver,
    onBack: () -> Unit,
) {
    val repo = remember { KoinJavaComponent.get<RankedOriginContract>(RankedOriginContract::class.java) }
    val processor = remember { KoinJavaComponent.get<RankedOriginProcessor>(RankedOriginProcessor::class.java) }
    val ranked by remember { repo.userItemsFlow() }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val spacing = MaterialTheme.spacing
    var toRemove by remember { mutableStateOf<RankedOriginEntity?>(null) }

    PayamaxScaffold(
        title = stringResource(R.string.ranked_origins_title),
        navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
        onNavigationIconClick = onBack,
    ) { paddingValues ->
        val list = ranked
        when {
            list == null -> Unit
            list.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(spacing.large),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.ranked_origins_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(horizontal = spacing.medium, vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                items(list, key = { it.id }) { entry ->
                    RankedOriginRow(
                        entry = entry,
                        contentResolver = contentResolver,
                        onRemove = { toRemove = entry }
                    )
                }
            }
        }
    }

    toRemove?.let { entry ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text(stringResource(R.string.ranked_origins_remove_title)) },
            // The number is grouped and kept left to right inside the Persian sentence.
            text = { Text(stringResource(R.string.ranked_origins_remove_text, displayPhoneNumber(entry.origin))) },
            confirmButton = {
                TextButton(onClick = {
                    toRemove = null
                    scope.launch {
                        repo.remove(entry.id)
                        // Classify that sender's messages without the user's ranking from now on.
                        processor.ensureLoaded()
                    }
                }) {
                    Text(
                        text = stringResource(R.string.ranked_origins_remove),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { toRemove = null }) {
                    Text(stringResource(R.string.export_cancel))
                }
            }
        )
    }
}

@Composable
private fun RankedOriginRow(
    entry: RankedOriginEntity,
    contentResolver: ContentResolver,
    onRemove: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val isNumber = remember(entry.origin) { isPhoneNumber(entry.origin.toEnglishDigits()) }
    // Numbers show the contact's name when there is one; titles are shown as they are.
    val contactName by produceState<String?>(null, entry.origin) {
        if (isNumber) {
            value = withContext(Dispatchers.IO) {
                runCatching { ContactCache.getContact(entry.origin, contentResolver)?.name }.getOrNull()
            }
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = spacing.medium, top = spacing.small, bottom = spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                OriginText(
                    text = contactName ?: entry.origin,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (contactName != null) {
                    OriginText(
                        text = entry.origin,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = categoryLabel(categoryOfUserRank(entry.rank)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.ranked_origins_remove),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun categoryLabel(clazz: PayamakUsabilityClass): String = stringResource(
    when (clazz) {
        PayamakUsabilityClass.Important -> R.string.usability_important
        PayamakUsabilityClass.Usable -> R.string.usability_usable
        PayamakUsabilityClass.Unknown -> R.string.usability_unknown
        PayamakUsabilityClass.Spam -> R.string.usability_spam
    }
)
