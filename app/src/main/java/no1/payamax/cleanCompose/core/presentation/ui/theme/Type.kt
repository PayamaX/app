package no1.payamax.cleanCompose.core.presentation.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import no1.payamax.R
import no1.payamax.utils.AppLanguage



// Vazirmatn with standard digits (English digits stay English, Persian digits stay Persian):
// the app font in Persian and the font of incoming messages.
val PersianFont = FontFamily(
    Font(R.font.vazirmatn_light, FontWeight.Light),
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

/** The font of incoming messages. */
val IncomingMessageFont = PersianFont

/** Dastkhat with standard digits, a handwriting-like face: the font of the user's own messages. */
val OutgoingMessageFont = FontFamily(
    Font(R.font.dastkhat_light, FontWeight.Light),
    Font(R.font.dastkhat_regular, FontWeight.Normal),
    Font(R.font.dastkhat_medium, FontWeight.Medium),
    Font(R.font.dastkhat_semibold, FontWeight.SemiBold),
    Font(R.font.dastkhat_bold, FontWeight.Bold),
)

/** The app font in Persian; the system font in English, whose digits are Latin. */
fun typographyFor(language: AppLanguage): Typography = when (language) {
    AppLanguage.PERSIAN -> persianTypography
    AppLanguage.ENGLISH -> englishTypography
}

private val persianTypography = typographyWith(PersianFont)
private val englishTypography = typographyWith(FontFamily.SansSerif)

private fun typographyWith(font: FontFamily) = Typography(

    displayLarge = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp
    ),
    displayMedium = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp
    ),
    displaySmall = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp
    ),
    titleLarge = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp
    ),
    titleMedium = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp
    ),
    titleSmall = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp
    ),
    bodySmall = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp
    ),
    labelLarge = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp
    ),
    labelMedium = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    ),
    labelSmall = TextStyle(
        fontFamily = font,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp
    )
)
