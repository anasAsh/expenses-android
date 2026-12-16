package com.anasexpenses.budget.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.components.Donut
import com.anasexpenses.budget.ui.components.DonutSlice
import com.anasexpenses.budget.ui.theme.LocalSpacing

/**
 * Bento tile: category-share donut + a compact legend (top 3, with the rest
 * collapsed into "Other").
 */
@Composable
fun WhereItGoesTile(
    rows: List<CategorySpendRow>,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current

    // Top 3 by abs spend; everything else collapses into "Other".
    // Excluded categories are left out so the slices add up to the "Spent this cycle" headline.
    val nonZero = rows.filter { it.spentMilliJod > 0L && !it.category.excludedFromSpend }
        .sortedByDescending { it.spentMilliJod }
    val top = nonZero.take(3)
    val rest = nonZero.drop(3).sumOf { it.spentMilliJod }
    val otherLabel = stringResource(R.string.home_donut_other)
    val emptyLabel = stringResource(R.string.home_donut_empty)

    val palette = sliceColors()
    val slices: List<DonutSlice> = buildList {
        top.forEachIndexed { i, row ->
            add(
                DonutSlice(
                    label = row.category.name,
                    valueMilliJod = row.spentMilliJod,
                    color = palette[i % palette.size],
                ),
            )
        }
        if (rest > 0L) {
            add(DonutSlice(label = otherLabel, valueMilliJod = rest, color = palette.last()))
        }
    }

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(s.lg),
            verticalArrangement = Arrangement.spacedBy(s.sm),
        ) {
            Text(
                stringResource(R.string.home_where_tile_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Donut(
                    slices = slices,
                    accessibilityLabel = donutCd(slices, emptyLabel),
                )
            }
            if (slices.isEmpty()) {
                Text(
                    text = emptyLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                slices.forEach { slice ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(s.sm),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(slice.color),
                        )
                        Text(
                            text = slice.label,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun sliceColors(): List<Color> = listOf(
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.tertiary,
    MaterialTheme.colorScheme.secondary,
    MaterialTheme.colorScheme.outline,
)

private fun donutCd(slices: List<DonutSlice>, emptyLabel: String): String {
    if (slices.isEmpty()) return emptyLabel
    val total = slices.sumOf { it.valueMilliJod }.coerceAtLeast(1L)
    return slices.joinToString("; ") { s ->
        val pct = (s.valueMilliJod * 100 / total).toInt()
        "${s.label} $pct%"
    }
}

