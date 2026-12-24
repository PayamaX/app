package no1.payamax.composables

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Person
import no1.payamax.utils.isolatedByFirstLetter
import no1.payamax.modules.payamak.StoredSim
import androidx.compose.runtime.collectAsState
import no1.payamax.utils.PhoneDigits
import no1.payamax.utils.UserPreferences
import no1.payamax.utils.isPhoneNumber
import no1.payamax.utils.toEnglishDigits
import no1.payamax.utils.toPersianDigits
import org.koin.java.KoinJavaComponent
import androidx.compose.ui.platform.LocalContext
import no1.payamax.utils.SimCard
import no1.payamax.utils.SimCards
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Publish
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import no1.payamax.R
import no1.payamax.contracts.Origin
import no1.payamax.cleanCompose.core.presentation.ui.theme.IncomingMessageFont
import no1.payamax.cleanCompose.core.presentation.ui.theme.OutgoingMessageFont
import no1.payamax.cleanCompose.core.presentation.ui.theme.PersianFont
import no1.payamax.utils.AppLanguage
import no1.payamax.utils.CalendarType
import no1.payamax.utils.formatPhoneForDisplay
import no1.payamax.utils.localizedDigits
import no1.payamax.utils.toFormattedDateString
import java.util.Calendar
import java.util.Locale

/**
 * Detects the dominant direction of [text] by counting strong directional characters.
 * SMS bodies often start with a Latin brand name followed by Persian text (or the reverse),
 * so "first strong character" is not reliable; the majority wins instead. Ties fall back to
 * the first strong character, and text without any strong character returns null.
 */
fun detectTextDirection(text: CharSequence, sampleLength: Int = 400): TextDirection? {
    var rtl = 0
    var ltr = 0
    var first: TextDirection? = null
    val end = minOf(text.length, sampleLength)
    for (i in 0 until end) {
        when (Character.getDirectionality(text[i])) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> {
                rtl++
                if (first == null) first = TextDirection.Rtl
            }
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> {
                ltr++
                if (first == null) first = TextDirection.Ltr
            }
        }
    }
    return when {
        rtl > ltr -> TextDirection.Rtl
        ltr > rtl -> TextDirection.Ltr
        else -> first
    }
}

/** Letters and digits are [Persian] or [NonPersian]; spaces, punctuation and emoji are neither. */
private enum class TextKind { Persian, NonPersian }

/**
 * The kind of [codePoint]; null if it is neither. Persian is the whole Arabic script, so Arabic,
 * Kurdish and Urdu too: the Persian fonts have their letters. ASCII digits are NonPersian.
 */
private fun kindOf(codePoint: Int): TextKind? = when {
    !Character.isLetterOrDigit(codePoint) -> null
    // The block is checked too, as Unicode shares the stretching line of "ســلام" between scripts.
    Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.ARABIC ||
        Character.UnicodeBlock.of(codePoint) == Character.UnicodeBlock.ARABIC -> TextKind.Persian
    else -> TextKind.NonPersian
}

/** Whether [codePoint] is drawn on the character before it, such as an accent or the box of "1️⃣". */
private fun isCombining(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}

/**
 * Ranges of [text] to draw in the NonPersian font: runs of NonPersian letters and digits, together
 * with the spaces and punctuation between them ("Bank Melli", "12,500,000", "https://x.ir/a").
 * Neutral characters at a run's edges stay with the surrounding Persian text.
 */
fun nonPersianRuns(text: CharSequence): List<IntRange> {
    val runs = mutableListOf<IntRange>()
    var start = -1
    var end = -1 // After the run's last NonPersian character.
    var i = 0
    while (i < text.length) {
        val codePoint = Character.codePointAt(text, i)
        val next = i + Character.charCount(codePoint)
        when (kindOf(codePoint)) {
            TextKind.NonPersian -> {
                if (start < 0) start = i
                end = next
            }
            TextKind.Persian -> {
                if (start >= 0) runs += start until end
                start = -1
            }
            // Different fonts would tear a character and its marks apart.
            null -> if (start >= 0 && i == end && isCombining(codePoint)) end = next
        }
        i = next
    }
    if (start >= 0) runs += start until end
    return runs
}

/**
 * NonPersian parts are drawn in the system font (Roboto, or Android's font for the script), slightly
 * larger to match the Persian fonts' size.
 */
private val nonPersianSpan = SpanStyle(fontFamily = FontFamily.SansSerif, fontSize = 1.05.em)

/** [text] with its [nonPersianRuns] in the NonPersian font; plain text if it has none. */
fun withNonPersianFont(text: String): AnnotatedString {
    val runs = nonPersianRuns(text)
    if (runs.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (run in runs) addStyle(nonPersianSpan, run.first, run.last + 1)
    }
}

private const val RTL_MARK = '\u200F'
private const val LTR_MARK = '\u200E'

/**
 * [text] with an invisible direction mark in front of each line, so that a layout using the first
 * strong character ([TextDirection.Content]) gives every line the dominant direction of its own
 * content. Lines without letters, such as a code or an amount, follow the message as a whole.
 */
fun withLineDirections(text: String): String {
    val messageDirection = detectTextDirection(text) ?: return text
    return text.split('\n').joinToString("\n") { line ->
        when {
            line.isBlank() -> line
            (detectTextDirection(line) ?: messageDirection) == TextDirection.Rtl -> RTL_MARK + line
            else -> LTR_MARK + line
        }
    }
}

/**
 * Message body text with each line laid out in the direction of its own content, in [fontFamily]:
 * [IncomingMessageFont] for received messages, [OutgoingMessageFont] for the user's own.
 */
@Composable
fun DirectionalText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    fontFamily: FontFamily = IncomingMessageFont,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val styled = remember(text) { withNonPersianFont(withLineDirections(text)) }
    Text(
        text = styled,
        modifier = modifier,
        // Persian words keep the message font in English too; withNonPersianFont covers the rest.
        style = style.copy(
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            fontFamily = fontFamily,
        ),
        color = color,
        maxLines = maxLines,
        overflow = overflow,
    )
}

/**
 * Sender name / number. Left-to-right sender IDs and phone numbers are laid out that way in the
 * NonPersian font (so digits and "+" read naturally); Persian names keep the app font
 * and right-to-left layout.
 */
@Composable
fun OriginText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    // Phone numbers are grouped for reading ("(+98) 912 345 6789") and shown in the chosen
    // digits; names are left as they are.
    val digits = currentPhoneDigits()
    val isNumber = remember(text) { isPhoneNumber(text) }
    val shown = remember(text, digits) {
        val grouped = formatPhoneForDisplay(text)
        if (isNumber && digits == PhoneDigits.PERSIAN) grouped.toPersianDigits() else grouped
    }
    val resolved = remember(shown, style, isNumber) {
        val direction = if (isNumber) TextDirection.Ltr else detectTextDirection(shown) ?: TextDirection.Ltr
        if (isNumber && digits == PhoneDigits.PERSIAN) {
            // Numbers read left to right in Persian too.
            style.copy(textDirection = TextDirection.Ltr, fontFamily = PersianFont)
        } else if (direction == TextDirection.Ltr) {
            style.copy(textDirection = TextDirection.Ltr, fontFamily = FontFamily.SansSerif)
        } else {
            style.copy(textDirection = TextDirection.Rtl, fontFamily = PersianFont)
        }
    }
    // Persian names may still contain NonPersian words or digits; draw those in their font too.
    // Left-to-right names are already entirely in the NonPersian font.
    val styled = remember(shown, resolved) {
        if (resolved.fontFamily == FontFamily.SansSerif) AnnotatedString(shown) else withNonPersianFont(shown)
    }
    Text(
        text = styled,
        modifier = modifier,
        style = resolved,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
    )
}

/** Marks everything about reporting messages to the server: an arrow pointing up to a line. */
val ReportIcon = Icons.Outlined.Publish

/** The avatar of any sender without a photo: contacts, numbers and titled senders such as Snapp alike. */
@Composable
fun DefaultAvatar(color: Color, size: Dp) {
    Icon(imageVector = Icons.Default.Person, contentDescription = null, tint = color, modifier = Modifier.size(size))
}

/** Displayable phone number of [origin] if it differs from its displayable name. */
fun Origin.secondaryNumber(): String? {
    val number = number?.displayable() ?: return null
    return if (number != displayable()) number else null
}

/** Current time in millis, refreshed every [periodMillis] so relative times stay accurate. */
@Composable
fun rememberCurrentTimeMillis(periodMillis: Long = 60_000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMillis) {
        while (true) {
            delay(periodMillis - (System.currentTimeMillis() % periodMillis))
            now = System.currentTimeMillis()
        }
    }
    return now
}

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/**
 * A phone number to show inside other text: grouped, in the chosen digits, and isolated so that it
 * reads left to right in Persian text too. Text that is not a number is only isolated.
 */
@Composable
fun displayPhoneNumber(number: String): String {
    val digits = currentPhoneDigits()
    val shown = if (isPhoneNumber(number.toEnglishDigits())) {
        val grouped = formatPhoneForDisplay(number.toEnglishDigits())
        if (digits == PhoneDigits.PERSIAN) grouped.toPersianDigits() else grouped
    } else number
    return "\u2066$shown\u2069"
}

/** The digits to show phone numbers in, as chosen in the settings. */
@Composable
fun currentPhoneDigits(): PhoneDigits {
    val userPreferences = remember { KoinJavaComponent.get<UserPreferences>(UserPreferences::class.java) }
    val chosen by userPreferences.phoneDigits.collectAsState()
    return chosen.resolvedFor(currentAppLanguage())
}

/** The language the screen is shown in, for text that isn't in string resources. */
@Composable
fun currentAppLanguage(): AppLanguage {
    val code = LocalConfiguration.current.locales[0].language
    return AppLanguage.entries.firstOrNull { it.code == code } ?: AppLanguage.PERSIAN
}

/** "Just now", "5 min ago", "3 h ago", "Yesterday", "4 days ago", or the date for older times. */
@Composable
fun relativeTimeString(
    timeInMillis: Long,
    now: Long,
    calendarType: CalendarType = CalendarType.PERSIAN,
): String {
    val language = currentAppLanguage()
    fun Number.localized(): String = toString().localizedDigits(language)

    val diff = now - timeInMillis
    val dayDiff = remember(timeInMillis, now) { calendarDayDifference(timeInMillis, now) }
    return when {
        diff < MINUTE -> stringResource(R.string.time_just_now)
        diff < HOUR -> stringResource(R.string.time_minutes_ago, (diff / MINUTE).localized())
        dayDiff == 0 -> stringResource(R.string.time_hours_ago, (diff / HOUR).localized())
        dayDiff == 1 -> stringResource(R.string.time_yesterday)
        dayDiff in 2..6 -> stringResource(R.string.time_days_ago, dayDiff.localized())
        else -> formattedDateString(timeInMillis, calendarType)
    }
}

/** The date with its weekday, in the language of the screen. */
@Composable
fun formattedDateString(timeInMillis: Long, calendarType: CalendarType): String {
    val language = currentAppLanguage()
    val resources = LocalResources.current
    return remember(timeInMillis, calendarType, language, resources) {
        timeInMillis.toFormattedDateString(calendarType, language) { resources.getStringArray(it) }
    }
}

private fun calendarDayDifference(from: Long, to: Long): Int {
    val start = Calendar.getInstance(Locale.ENGLISH).apply {
        timeInMillis = from
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val end = Calendar.getInstance(Locale.ENGLISH).apply {
        timeInMillis = to
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    // Round to absorb DST shifts.
    return Math.round((end.timeInMillis - start.timeInMillis) / (24.0 * HOUR)).toInt()
}

/** Relative time label with the exact time available on detail screens. */
@Composable
fun RelativeTimeText(
    timeInMillis: Long,
    now: Long,
    modifier: Modifier = Modifier,
    calendarType: CalendarType = CalendarType.PERSIAN,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        text = relativeTimeString(timeInMillis, now, calendarType),
        modifier = modifier,
        style = style,
        color = color,
        maxLines = 1,
    )
}

/** The [SimCards] of this screen. */
@Composable
fun rememberSimCards(): SimCards {
    val context = LocalContext.current
    return remember(context) { SimCards(context.applicationContext) }
}

/** "Irancell": the SIM's carrier, in the direction of its first letter; "SIM 1" only when the carrier isn't known. */
@Composable
fun simLabel(sim: SimCard): String =
    sim.carrier?.takeIf { it.isNotBlank() }?.isolatedByFirstLetter()
        ?: stringResource(R.string.sim_label, sim.slotIndex + 1).localizedDigits(currentAppLanguage())

/** "Irancell": the SIM's stored name, in the direction of its first letter; its slot ("SIM 2") only when it has no name, else null. */
@Composable
fun storedSimLabel(sim: StoredSim, slot: SimCard?): String? =
    sim.name?.takeIf { it.isNotBlank() }?.isolatedByFirstLetter()
        ?: slot?.let { stringResource(R.string.sim_label, it.slotIndex + 1).localizedDigits(currentAppLanguage()) }

/** The font of a message body: [OutgoingMessageFont] for the user's own messages, else [IncomingMessageFont]. */
fun messageFontOf(isOutgoing: Boolean): FontFamily =
    if (isOutgoing) OutgoingMessageFont else IncomingMessageFont
