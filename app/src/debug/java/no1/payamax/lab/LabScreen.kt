package no1.payamax.lab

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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import no1.payamax.R
import no1.payamax.composables.DirectionalText
import no1.payamax.composables.OriginText
import no1.payamax.composables.PaxScaffold
import no1.payamax.composables.categoryLabel
import no1.payamax.composables.currentPhoneDigits
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.theme.spacing
import no1.payamax.utils.PhoneDigits
import no1.payamax.utils.toEnglishDigits
import no1.payamax.utils.toPersianDigits
import java.util.Locale

@Composable
fun LabScreen(
    state: LabUiState,
    ruleNames: Map<String, Int>,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onReload: () -> Unit,
    onLoadMore: () -> Unit,
) {
    PaxScaffold(
        title = stringResource(R.string.lab_title),
        navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
        onNavigationIconClick = onBack,
        actions = {
            if (state.loggedIn) {
                IconButton(onClick = onReload, enabled = !state.loading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.lab_reload))
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            val total = state.total
            when {
                !state.loggedIn -> Login(state, onLogin, onLogout, modifier = Modifier.align(Alignment.Center))
                // Kept out of the list, which would stay scrolled to it when the reports come in above.
                total == null -> LoadStatus(state, onLoadMore, modifier = Modifier.align(Alignment.Center))
                else -> Results(state, ruleNames, total, onLoadMore)
            }
        }
    }
}

@Composable
private fun Login(state: LabUiState, onLogin: () -> Unit, onLogout: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier.padding(spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        state.error?.let { ErrorText(it) }
        if (state.loading) {
            CircularProgressIndicator()
        } else {
            Text(
                text = stringResource(R.string.lab_login_text),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onLogin) { Text(stringResource(R.string.lab_login)) }
            Text(
                text = stringResource(R.string.lab_logout_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            OutlinedButton(onClick = onLogout) { Text(stringResource(R.string.lab_logout)) }
        }
    }
}

@Composable
private fun Results(state: LabUiState, ruleNames: Map<String, Int>, total: Long, onLoadMore: () -> Unit) {
    val spacing = MaterialTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = spacing.medium, vertical = spacing.small),
        verticalArrangement = Arrangement.spacedBy(spacing.mediumSmall),
    ) {
        item(key = "summary") {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                Text(
                    text = if (total == 0L) stringResource(R.string.lab_empty)
                    else inChosenDigits(stringResource(R.string.lab_count, state.results.size, total)),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.lab_context_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(state.results, key = { it.report.globalId.toString() }) { ResultCard(it, ruleNames) }
        item(key = "footer") { LoadStatus(state, onLoadMore, modifier = Modifier.fillMaxWidth()) }
    }
}

/** The error of the last load, and its progress or a button to load the next page. */
@Composable
private fun LoadStatus(state: LabUiState, onLoadMore: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier.padding(spacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.small),
    ) {
        state.error?.let { ErrorText(it) }
        when {
            state.loading -> CircularProgressIndicator()
            state.total == null -> OutlinedButton(onClick = onLoadMore) { Text(stringResource(R.string.lab_reload)) }
            state.hasMore -> OutlinedButton(onClick = onLoadMore) { Text(stringResource(R.string.lab_load_more)) }
        }
    }
}

/** Everything known about one report, and every rule's result for it. */
@Composable
private fun ResultCard(result: LabResult, ruleNames: Map<String, Int>) {
    val spacing = MaterialTheme.spacing
    val report = result.report
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier.padding(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                OriginText(
                    text = report.origin.orEmpty(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                val body = report.body
                if (body != null) {
                    DirectionalText(text = body, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(
                        text = stringResource(R.string.lab_body_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                SectionTitle(stringResource(R.string.lab_section_result))
                Field(R.string.lab_verdict, categoryLabel(result.usability.clazz), categoryColor(result.usability.clazz))
                Field(R.string.lab_rate, rateText(result.usability.rate.probability))
                result.matchesHuman?.let { matches ->
                    Text(
                        text = stringResource(if (matches) R.string.lab_match else R.string.lab_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (matches) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                if (result.userOverride) {
                    Text(stringResource(R.string.lab_user_override), style = MaterialTheme.typography.bodySmall)
                }
                for (rule in result.usability.processResults) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                        val color = if (rule.related) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant
                        val weight = if (rule.related) FontWeight.Bold else FontWeight.Normal
                        val style = MaterialTheme.typography.bodySmall.copy(fontWeight = weight)
                        val name = ruleNames[rule.name]?.let { stringResource(it) } ?: rule.name
                        Text(
                            text = listOf(name, rule.message).filter { it.isNotBlank() }.joinToString(": "),
                            style = style,
                            color = color,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = rule.rate?.let { rateText(it) } ?: stringResource(R.string.lab_no_opinion),
                            style = style,
                            color = color,
                        )
                    }
                }

                SectionTitle(stringResource(R.string.lab_section_report))
                Field(R.string.lab_detected, diagnosticsLabel(report.detectedDiagnostics?.value))
                Field(R.string.lab_expected, diagnosticsLabel(report.expectedDiagnostics?.value))
                Field(R.string.lab_decided, diagnosticsLabel(report.decidedDiagnostics?.value))
                Field(R.string.lab_state, report.state?.value)
                Field(R.string.lab_reporter_comment, report.reporterComment)
                Field(R.string.lab_reviewer_comment, report.reviewerComment)
                Field(R.string.lab_report_id, report.globalId?.toString())
                Field(R.string.lab_reporter_id, report.reporterUserGlobalId?.toString())
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(text = text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Field(label: Int, value: String?, color: Color = Color.Unspecified) {
    Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(2f),
        )
        Text(
            text = value?.takeIf { it.isNotBlank() } ?: "—",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(3f),
        )
    }
}

@Composable
private fun ErrorText(error: LabError) {
    Text(
        text = listOfNotNull(
            stringResource(error.message),
            error.detail,
            if (error.logoutFailed) stringResource(R.string.lab_error_logout) else null,
        ).joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun diagnosticsLabel(diagnostics: String?): String? = usabilityClassOf(diagnostics)?.let { categoryLabel(it) }

@Composable
private fun categoryColor(clazz: PayamakUsabilityClass): Color = when (clazz) {
    PayamakUsabilityClass.Spam -> MaterialTheme.colorScheme.error
    PayamakUsabilityClass.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.primary
}

@Composable
private fun rateText(rate: Double): String = inChosenDigits(String.format(Locale.US, "%.3f", rate))

/** [text] with its digits as chosen in the settings for phone numbers. */
@Composable
private fun inChosenDigits(text: String): String =
    if (currentPhoneDigits() == PhoneDigits.PERSIAN) text.toPersianDigits() else text.toEnglishDigits()
