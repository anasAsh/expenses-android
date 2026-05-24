package com.anasexpenses.budget.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.anasexpenses.budget.R

// =============================================================================
// Font families (bundled .ttf in res/font/). IBM Plex, OFL-licensed.
// =============================================================================

val PlexSans: FontFamily = FontFamily(
    Font(R.font.ibm_plex_sans_400, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_500, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_600, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_700, FontWeight.Bold),
)

val PlexSansArabic: FontFamily = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_400, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_500, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_600, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_700, FontWeight.Bold),
)

val PlexMono: FontFamily = FontFamily(
    Font(R.font.ibm_plex_mono_400, FontWeight.Normal),
    Font(R.font.ibm_plex_mono_500, FontWeight.Medium),
    Font(R.font.ibm_plex_mono_600, FontWeight.SemiBold),
)

/**
 * Pick the right text family for the active locale.
 * Latin-script locales use Plex Sans; Arabic uses Plex Sans Arabic.
 * Both have matching x-height so layouts don't shift on locale change.
 */
@Composable
fun rememberTextFamilyForLocale(): FontFamily {
    val locale = LocalConfiguration.current.locales[0]
    return if (locale.language == "ar") PlexSansArabic else PlexSans
}

// =============================================================================
// Material 3 Typography roles.
// =============================================================================

val BudgetTypography: Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Bold,
        fontSize = 48.sp, lineHeight = 56.sp, letterSpacing = (-0.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Bold,
        fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = (-0.25).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp, lineHeight = 40.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp, lineHeight = 36.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp, lineHeight = 32.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp, lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp, lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Normal,
        fontSize = 16.sp, lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = PlexSans, fontWeight = FontWeight.Medium,
        fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.5.sp,
    ),
)

// =============================================================================
// Custom typography roles for monetary amounts.
// Material 3's Typography doesn't include a "money" role — we add one because
// amounts must use tabular figures so columns don't shift as values tick.
// Consumed via [LocalAmountTypography] inside MoneyText.
// =============================================================================

@Immutable
data class AmountTypography(
    val large: TextStyle,
    val medium: TextStyle,
    val small: TextStyle,
)

val LocalAmountTypography = staticCompositionLocalOf {
    AmountTypography(
        large = TextStyle(
            fontFamily = PlexMono, fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp,
        ),
        medium = TextStyle(
            fontFamily = PlexMono, fontWeight = FontWeight.Medium,
            fontSize = 16.sp, lineHeight = 22.sp,
        ),
        small = TextStyle(
            fontFamily = PlexMono, fontWeight = FontWeight.Medium,
            fontSize = 14.sp, lineHeight = 20.sp,
        ),
    )
}
