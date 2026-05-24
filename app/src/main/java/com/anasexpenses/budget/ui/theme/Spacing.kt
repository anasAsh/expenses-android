package com.anasexpenses.budget.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// =============================================================================
// Spacing scale — strict 4-dp grid. Every Modifier.padding in the app should
// resolve to one of these via LocalSpacing.current.
// =============================================================================

@Immutable
data class Spacing(
    val xs:   Dp =  4.dp,
    val sm:   Dp =  8.dp,
    val md:   Dp = 12.dp,
    val lg:   Dp = 16.dp,
    val xl:   Dp = 24.dp,
    val xxl:  Dp = 32.dp,
    val xxxl: Dp = 48.dp,
)

val LocalSpacing = staticCompositionLocalOf { Spacing() }
