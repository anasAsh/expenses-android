package com.anasexpenses.budget.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// =============================================================================
// Brand & semantic palette
// Source of truth for every Color in the app. No `Color(0xFF…)` outside this file.
// Tokens defined in claude-docs/UX_Audit_and_Design_System.md §2.2.
// =============================================================================

// --- Petrol blue (brand / primary) ---
// 700 is the same hue as the original #0F4C81, lifted in chroma so accents read as colour
// rather than near-navy on the airy white/grey surfaces.
val PetrolBlue700 = Color(0xFF145FB0)
val PetrolBlue200 = Color(0xFF8FBFF0)
val PetrolBlue50  = Color(0xFFDCE9FA)
val PetrolBlueInk = Color(0xFF0B2540)
val PetrolBlue900 = Color(0xFF163A60)

// --- Slate (secondary / neutral accent) ---
val Slate600 = Color(0xFF5C6B73)
val Slate200 = Color(0xFFA3B0B8)
val SlateInk = Color(0xFF16202A)

// --- Amber (caution / approaching limit) ---
val Amber700 = Color(0xFF9A6B00)
val Amber200 = Color(0xFFFFC964)
val AmberInk = Color(0xFF3A2700)

// --- Currency green (positive money events: refunds, under budget) ---
val Currency700 = Color(0xFF1F7A4D)
val Currency200 = Color(0xFF7FD0A1)
val CurrencyInk = Color(0xFF063822)

// --- Danger / destructive ---
val Danger700 = Color(0xFFB3261E)
val Danger200 = Color(0xFFFFB4AB)
val DangerInk = Color(0xFF690005)

// --- Neutrals (light) ---
val LightBackground   = Color(0xFFF3F5F9)
val LightSurface      = Color(0xFFFFFFFF)
val LightSurfaceVar   = Color(0xFFEEF1F5)
val LightOutline      = Color(0xFFD2D7DE)
val LightOutlineVar   = Color(0xFFE9ECF1)

// --- Category accents ---
// Mid-tone hues that hold up on both white and near-black surfaces. A category keeps the same
// accent everywhere it appears (list avatar, breakdown bar, legend) via [categoryAccentFor].
val CategoryAccents: List<Color> = listOf(
    Color(0xFF2F7DE1), // blue
    Color(0xFF12A594), // teal
    Color(0xFFE5892A), // orange
    Color(0xFF8E5BD9), // violet
    Color(0xFFE0527A), // rose
    Color(0xFF3FA34D), // green
    Color(0xFFC79A0E), // gold
    Color(0xFF4B8FA6), // steel
    Color(0xFF5B6CE0), // indigo
    Color(0xFF1BA7D6), // cyan
    Color(0xFFB0764A), // clay
    Color(0xFFC04FB8), // magenta
)
val CategoryAccentNone = Color(0xFF8A97A6)
/** The folded "Other" slice: lighter than [CategoryAccentNone] so the two greys stay apart. */
val CategoryAccentOther = Color(0xFFC3CBD6)

/** Stable accent for a category name; [CategoryAccentNone] when there is no category. */
fun categoryAccentFor(categoryName: String?): Color {
    if (categoryName.isNullOrBlank()) return CategoryAccentNone
    return CategoryAccents[Math.floorMod(categoryName.trim().lowercase().hashCode(), CategoryAccents.size)]
}

// --- Neutrals (dark) ---
val NearBlack       = Color(0xFF0E1116)
val Bento           = Color(0xFF161A22)
val BentoLifted     = Color(0xFF1E232C)
val OutlineDark     = Color(0xFF2A2F38)
val OutlineSoft     = Color(0xFF1F242C)
val OnDarkPrimary   = Color(0xFFE6EAEF)

// =============================================================================
// ColorScheme tables.
// Phase 0: declared but NOT yet used as the active theme — Theme.kt still
// composes the existing SeedGreen scheme. Phase 1 flips the switch.
// =============================================================================

internal val LightColors: ColorScheme = lightColorScheme(
    primary               = PetrolBlue700,
    onPrimary             = Color.White,
    primaryContainer      = PetrolBlue50,
    onPrimaryContainer    = PetrolBlueInk,
    secondary             = Slate600,
    onSecondary           = Color.White,
    secondaryContainer    = LightSurfaceVar,
    onSecondaryContainer  = SlateInk,
    tertiary              = Amber700,
    onTertiary            = Color.White,
    tertiaryContainer     = Color(0xFFFFF1CF),
    onTertiaryContainer   = AmberInk,
    error                 = Danger700,
    onError               = Color.White,
    errorContainer        = Color(0xFFFFDAD6),
    onErrorContainer      = DangerInk,
    background            = LightBackground,
    onBackground          = SlateInk,
    surface               = LightSurface,
    onSurface             = SlateInk,
    surfaceVariant        = LightSurfaceVar,
    onSurfaceVariant      = Slate600,
    outline               = LightOutline,
    outlineVariant        = LightOutlineVar,
    scrim                 = Color.Black,
    // Without these, Material 3 falls back to its baseline purple-tinted containers, which
    // is what made cards and the nav bar look mauve.
    surfaceContainerLowest  = Color(0xFFFFFFFF),
    surfaceContainerLow     = Color(0xFFF8F9FB),
    surfaceContainer        = Color(0xFFF1F3F7),
    surfaceContainerHigh    = Color(0xFFEBEEF3),
    surfaceContainerHighest = Color(0xFFE4E8EE),
    surfaceBright           = Color(0xFFFFFFFF),
    surfaceDim              = Color(0xFFDDE1E8),
)

internal val DarkColors: ColorScheme = darkColorScheme(
    primary               = PetrolBlue200,
    onPrimary             = PetrolBlueInk,
    primaryContainer      = PetrolBlue900,
    onPrimaryContainer    = PetrolBlue50,
    secondary             = Slate200,
    onSecondary           = SlateInk,
    secondaryContainer    = BentoLifted,
    onSecondaryContainer  = Slate200,
    tertiary              = Amber200,
    onTertiary            = AmberInk,
    tertiaryContainer     = Color(0xFF5A4400),
    onTertiaryContainer   = Color(0xFFFFE9B8),
    error                 = Danger200,
    onError               = DangerInk,
    errorContainer        = Color(0xFF93000A),
    onErrorContainer      = Color(0xFFFFDAD6),
    background            = NearBlack,
    onBackground          = OnDarkPrimary,
    surface               = Bento,
    onSurface             = OnDarkPrimary,
    surfaceVariant        = BentoLifted,
    onSurfaceVariant      = Slate200,
    outline               = OutlineDark,
    outlineVariant        = OutlineSoft,
    scrim                 = Color.Black,
    surfaceContainerLowest  = NearBlack,
    surfaceContainerLow     = Color(0xFF12151B),
    surfaceContainer        = Bento,
    surfaceContainerHigh    = BentoLifted,
    surfaceContainerHighest = Color(0xFF262C36),
    surfaceBright           = Color(0xFF2A303A),
    surfaceDim              = NearBlack,
)

// =============================================================================
// Money-state semantic tokens. Used by StatusPill, CategoryProgressCard, etc.
// These are *not* part of ColorScheme because Material 3 doesn't model them;
// we expose them through the theme's CompositionLocal layer instead.
// =============================================================================

// "Positive money" (refunds, under budget, on pace)
val SuccessOnLight = Currency700
val SuccessContainerOnLight = Color(0xFFCFEBDB)
val OnSuccessOnLight = Color.White
val OnSuccessContainerOnLight = CurrencyInk

val SuccessOnDark = Currency200
val SuccessContainerOnDark = Color(0xFF0F4F2E)
val OnSuccessOnDark = CurrencyInk
val OnSuccessContainerOnDark = Color(0xFFCFEBDB)
