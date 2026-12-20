package no1.payamax.cleanCompose.core.presentation.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import no1.payamax.R
import no1.payamax.utils.AppLanguage



// IRANYekan with real light / regular / bold faces. Previously every face was registered at
// the default (normal) weight, so the older Yekan face was always used and bold was faked.
// Its faces draw Persian shapes for the ASCII digits too, so English text must not use it.
val PersianFont = FontFamily(
    Font(R.font.iran_yekan_light_fa_num, FontWeight.Light),
    Font(R.font.iran_yekan_regular_fa_num, FontWeight.Normal),
    Font(R.font.iran_yekan_regular_fa_num, FontWeight.Medium),
    Font(R.font.iran_yekan_bold_fa_num, FontWeight.SemiBold),
    Font(R.font.iran_yekan_bold_fa_num, FontWeight.Bold),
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
