package com.anasexpenses.budget.ui.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.theme.LocalSpacing

@Composable
fun EmptyCategoriesCard(
    canCopy: Boolean,
    onCopyClick: () -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(s.lg),
            verticalArrangement = Arrangement.spacedBy(s.sm),
        ) {
            Text(
                text = stringResource(R.string.home_copy_empty_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.home_copy_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(s.sm),
            ) {
                FilledTonalButton(
                    onClick = onCopyClick,
                    enabled = canCopy,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.home_copy_last_cycle)) }
                TextButton(
                    onClick = onAddClick,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.home_add_category)) }
            }
        }
    }
}
