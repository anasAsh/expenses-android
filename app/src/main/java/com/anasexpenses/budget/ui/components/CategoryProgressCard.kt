package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.ui.theme.LocalSpacing

/**
 * Container color signaling a category's spend pressure.
 *  - excluded / no target → surfaceVariant (neutral)
 *  - <70% target → primaryContainer (calm)
 *  - 70–85% → secondaryContainer (notice)
 *  - 85–100% → tertiaryContainer (caution)
 *  - ≥100% → errorContainer (danger)
 */
@Composable
fun categoryCardContainerColor(
    excluded: Boolean,
    targetMilliJod: Long,
    spentMilliJod: Long,
): Color {
    val scheme = MaterialTheme.colorScheme
    if (excluded || targetMilliJod <= 0L) return scheme.surfaceVariant
    val utilization = spentMilliJod.coerceAtLeast(0L).toFloat() / targetMilliJod.toFloat()
    return when {
        utilization >= 1f -> scheme.errorContainer
        utilization >= 0.85f -> scheme.tertiaryContainer
        utilization >= 0.70f -> scheme.secondaryContainer
        else -> scheme.primaryContainer
    }
}

/**
 * List-style card for one budget category. Shows spent / target with a linear
 * progress bar. Tapping the body fires [onClick]; the trailing icons fire
 * [onEditClick] and [onDeleteClick].
 */
@Composable
fun CategoryProgressCard(
    category: CategoryEntity,
    spentMilliJod: Long,
    onClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    val target = category.monthlyTargetMilliJod
    val spent = spentMilliJod.coerceAtLeast(0L)
    val progress = if (target > 0L) (spent.toFloat() / target.toFloat()) else 0f

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = categoryCardContainerColor(
                excluded = category.excludedFromSpend,
                targetMilliJod = target,
                spentMilliJod = spent,
            ),
        ),
    ) {
        Column(modifier = Modifier.padding(s.lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).clickable(onClick = onClick),
                ) {
                    Text(category.name, style = MaterialTheme.typography.titleMedium)
                    if (category.excludedFromSpend) {
                        Text(
                            stringResource(R.string.category_excluded_badge),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                IconButton(onClick = onEditClick) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = stringResource(R.string.home_edit_category_cd),
                    )
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.home_delete_category_cd),
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
            ) {
                Spacer(modifier = Modifier.height(s.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(s.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MoneyText(milliJod = spent, size = MoneySize.Small, showCurrency = false)
                    Text("/", style = MaterialTheme.typography.bodyMedium)
                    MoneyText(milliJod = target, size = MoneySize.Small, showCurrency = true)
                }
                if (!category.excludedFromSpend && target > 0L) {
                    Spacer(modifier = Modifier.height(s.sm))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
