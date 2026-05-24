package com.anasexpenses.budget.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.theme.LocalSpacing

/**
 * Bento tile: count of transactions flagged needs-review. Tapping opens
 * the Transactions list filtered to needs-review.
 */
@Composable
fun NeedsReviewTile(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(s.lg),
            verticalArrangement = Arrangement.spacedBy(s.sm),
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(end = 0.dp),
            )
            Text(
                stringResource(R.string.home_needs_review_tile_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                pluralStringResource(R.plurals.home_needs_review_count, count, count),
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
}
