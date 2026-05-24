package com.anasexpenses.budget.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.Activity

/**
 * The app theme. Resolves the active color scheme from the system's light/dark
 * preference and applies the IBM Plex typography, bento shape scale, and
 * spacing/motion tokens.
 *
 * Status-bar icon appearance is matched to the active scheme so the chrome
 * stays legible against the chosen background.
 */
@Composable
fun BudgetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // statusBarColor is deprecated in favor of edge-to-edge + drawing the scheme
            // background ourselves; we still need the inset controller to keep the
            // status-bar icons readable against the active scheme.
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = BudgetTypography,
        shapes = BudgetShapes,
    ) {
        CompositionLocalProvider(
            LocalSpacing provides Spacing(),
            LocalMotion provides Motion(),
            content = content,
        )
    }
}
