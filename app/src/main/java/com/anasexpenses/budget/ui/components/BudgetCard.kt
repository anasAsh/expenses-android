package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.ui.theme.LocalSpacing

/**
 * Default bento-tile / list-card surface. Wraps Material 3 [Card] so every
 * surface in the app shares the same radius, padding, and elevation.
 *
 * Use this instead of `Card { … }` directly. For an elevated variant that
 * lifts above the page (level 2 shadow), use [BudgetElevatedCard].
 */
@Composable
fun BudgetCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val s = LocalSpacing.current
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(s.lg)) { content() }
    }
}

@Composable
fun BudgetElevatedCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val s = LocalSpacing.current
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(s.lg)) { content() }
    }
}
