package com.anasexpenses.budget.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// =============================================================================
// Font family. No fonts are bundled: text uses the device's own sans.
// =============================================================================

/**
 * UI text face: the device's own sans (Roboto, HONOR Sans, …). It keeps the app looking native
 * and current on each phone, and covers Arabic through the system fallback chain.
 */
val AppSans: FontFamily = FontFamily.Default

// =============================================================================
// Material 3 Typography roles.
// =============================================================================

val BudgetTypography: Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Bold,
        fontSize = 48.sp, lineHeight = 56.sp, letterSpacing = (-0.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Bold,
        fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = (-0.25).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp, lineHeight = 40.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp, lineHeight = 36.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp, lineHeight = 32.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Bold,
        fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.25).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp, lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Normal,
        fontSize = 16.sp, lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = AppSans, fontWeight = FontWeight.Medium,
        fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.5.sp,
    ),
)

// =============================================================================
// Custom typography roles for monetary amounts.
// Material 3's Typography doesn't include a "money" role — we add one because
// amounts must use tabular figures so columns don't shift as values tick.
// Tabular figures come from the text face's `tnum` feature, not a monospaced font.
// Consumed via [LocalAmountTypography] inside MoneyText.
// =============================================================================

@Immutable
data class AmountTypography(
    val large: TextStyle,
    val medium: TextStyle,
    val small: TextStyle,
)

/** OpenType feature that makes digits equal-width, so amounts align without a mono face. */
const val TABULAR_FIGURES = "tnum"

val LocalAmountTypography = staticCompositionLocalOf {
    AmountTypography(
        large = TextStyle(
            fontFamily = AppSans, fontWeight = FontWeight.Bold,
            fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp,
            fontFeatureSettings = TABULAR_FIGURES,
        ),
        medium = TextStyle(
            fontFamily = AppSans, fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp, lineHeight = 22.sp,
            fontFeatureSettings = TABULAR_FIGURES,
        ),
        small = TextStyle(
            fontFamily = AppSans, fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp, lineHeight = 20.sp,
            fontFeatureSettings = TABULAR_FIGURES,
        ),
    )
}
