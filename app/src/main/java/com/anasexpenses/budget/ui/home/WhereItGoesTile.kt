package com.anasexpenses.budget.ui.home

import androidx.compose.foundation.background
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.components.MoneySize
import com.anasexpenses.budget.ui.components.MoneyText
import com.anasexpenses.budget.ui.theme.CategoryAccentNone
import com.anasexpenses.budget.ui.theme.CategoryAccentOther
import com.anasexpenses.budget.ui.theme.LocalSpacing
import com.anasexpenses.budget.ui.theme.categoryAccentFor

/** How many categories get their own segment before the rest fold into "Other". */
private const val MAX_NAMED_SEGMENTS = 4

@Immutable
private data class SpendSegment(val label: String, val milliJod: Long, val color: Color)

/**
 * Where the cycle's money went: one segmented bar with a legend of the largest categories and
 * their amounts. Categories excluded from spend are left out so the segments add up to the
 * "Spent this cycle" headline; [unassignedMilliJod] (spend with no category yet) gets its own
 * neutral segment so it isn't invisible.
 */
@Composable
fun WhereItGoesTile(
    rows: List<CategorySpendRow>,
    unassignedMilliJod: Long,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    val cs = MaterialTheme.colorScheme

    val nonZero = rows.filter { it.spentMilliJod > 0L && !it.category.excludedFromSpend }
        .sortedByDescending { it.spentMilliJod }
    val rest = nonZero.drop(MAX_NAMED_SEGMENTS).sumOf { it.spentMilliJod }
    val otherLabel = stringResource(R.string.home_donut_other)
    val unassignedLabel = stringResource(R.string.home_unassigned_label)
    val segments: List<SpendSegment> = buildList {
        nonZero.take(MAX_NAMED_SEGMENTS).forEach { row ->
            add(SpendSegment(row.category.name, row.spentMilliJod, categoryAccentFor(row.category.name)))
        }
        if (rest > 0L) add(SpendSegment(otherLabel, rest, CategoryAccentOther))
        if (unassignedMilliJod > 0L) add(SpendSegment(unassignedLabel, unassignedMilliJod, CategoryAccentNone))
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = cs.surface, contentColor = cs.onSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(s.lg),
            verticalArrangement = Arrangement.spacedBy(s.md),
        ) {
            Text(
                stringResource(R.string.home_where_tile_title),
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurfaceVariant,
            )
            if (segments.isEmpty()) {
                Text(
                    text = stringResource(R.string.home_donut_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            } else {
                val total = segments.sumOf { it.milliJod }.coerceAtLeast(1L)
                val barDescription = segments.joinToString("; ") {
                    "${it.label} ${(it.milliJod * 100 / total).toInt()}%"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = barDescription },
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    segments.forEach { segment ->
                        Box(
                            modifier = Modifier
                                .weight(segment.milliJod.toFloat().coerceAtLeast(total / 100f))
                                .fillMaxHeight()
                                .background(segment.color),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(s.sm)) {
                    segments.forEach { segment ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(s.sm),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(segment.color),
                            )
                            Text(
                                text = segment.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            MoneyText(
                                milliJod = segment.milliJod,
                                size = MoneySize.Small,
                                showCurrency = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
