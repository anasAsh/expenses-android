package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.domain.money.formatJodDisplay
import com.anasexpenses.budget.ui.theme.LocalSpacing
import com.anasexpenses.budget.ui.theme.categoryAccentFor

/**
 * Colour signalling a category's spend pressure, used for its progress bar and status text.
 *  - under 85% of target → primary (calm)
 *  - 85–100% → tertiary (caution)
 *  - over target → error
 */
@Composable
fun categoryPressureColor(targetMilliJod: Long, spentMilliJod: Long): Color {
    val scheme = MaterialTheme.colorScheme
    return when {
        targetMilliJod <= 0L -> scheme.primary
        spentMilliJod > targetMilliJod -> scheme.error
        spentMilliJod * 100L >= targetMilliJod * 85L -> scheme.tertiary
        else -> scheme.primary
    }
}

/**
 * One budget category: accent dot and name, spent against target, and a slim progress bar
 * whose colour carries the pressure state. Tapping the body fires [onClick]; the trailing
 * icons fire [onEditClick] and [onDeleteClick].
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
    val cs = MaterialTheme.colorScheme
    val target = category.monthlyTargetMilliJod
    val spent = spentMilliJod.coerceAtLeast(0L)
    val tracked = !category.excludedFromSpend && target > 0L
    val pressure = categoryPressureColor(target, spent)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = cs.surface, contentColor = cs.onSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(start = s.lg, end = s.xs, top = s.xs, bottom = s.lg),
            verticalArrangement = Arrangement.spacedBy(s.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(s.sm),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(categoryAccentFor(category.name)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        category.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (category.excludedFromSpend) {
                        Text(
                            stringResource(R.string.category_excluded_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onEditClick) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.home_edit_category_cd),
                        tint = cs.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.home_delete_category_cd),
                        tint = cs.onSurfaceVariant,
                    )
                }
            }
            Column(
                modifier = Modifier.padding(end = s.md),
                verticalArrangement = Arrangement.spacedBy(s.sm),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(s.xs),
                ) {
                    MoneyText(milliJod = spent, size = MoneySize.Medium, showCurrency = false)
                    Text(
                        stringResource(R.string.home_summary_of_target, formatJodDisplay(target)),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (tracked) {
                        val remaining = target - spent
                        Text(
                            text = if (remaining >= 0L) {
                                stringResource(R.string.home_summary_left, formatJodDisplay(remaining))
                            } else {
                                stringResource(R.string.home_summary_over, formatJodDisplay(-remaining))
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (remaining >= 0L) cs.onSurfaceVariant else cs.error,
                        )
                    }
                }
                if (tracked) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(cs.surfaceContainerHigh),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((spent.toFloat() / target.toFloat()).coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(pressure),
                        )
                    }
                }
            }
        }
    }
}
