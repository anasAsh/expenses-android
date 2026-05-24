package com.anasexpenses.budget.ui.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

// =============================================================================
// Motion tokens. Durations in milliseconds.
// Exit timing is 60% of enter timing per Material motion guidance.
// =============================================================================

@Immutable
data class Motion(
    val short: Int = 150,    // micro-interactions, snackbar in/out
    val medium: Int = 250,   // card press, sheet slide
    val long: Int = 350,     // screen transitions, FAB show/hide
    val enterEasing: Easing = LinearOutSlowInEasing,   // entering the screen
    val exitEasing: Easing = FastOutLinearInEasing,    // leaving the screen
    val standardEasing: Easing = FastOutSlowInEasing,  // bidirectional state changes
)

val LocalMotion = staticCompositionLocalOf { Motion() }
