package com.anasexpenses.budget.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.components.MoneySize
import com.anasexpenses.budget.ui.components.MoneyText
import com.anasexpenses.budget.ui.components.Sparkline
import com.anasexpenses.budget.ui.components.StatusPill
import com.anasexpenses.budget.ui.components.StatusPillTone
import com.anasexpenses.budget.ui.theme.LocalSpacing

/**
 * Bento tile #1: month rollup with sparkline + projected pace status pill.
 */
@Composable
fun SummaryTile(
    spentMilliJod: Long,
    targetMilliJod: Long,
    dailySpend: List<Long>,
    projectedMilliJod: Long,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    val onPace = projectedMilliJod == Long.MIN_VALUE ||
        targetMilliJod <= 0L ||
        projectedMilliJod * 100L < targetMilliJod * 110L

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(s.lg),
            verticalArrangement = Arrangement.spacedBy(s.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.home_summary_tile_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StatusPill(
                    label = stringResource(
                        if (onPace) R.string.home_summary_on_pace
                        else R.string.home_summary_over_pace,
                    ),
                    tone = if (onPace) StatusPillTone.Success else StatusPillTone.Caution,
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(s.xs),
            ) {
                MoneyText(milliJod = spentMilliJod, size = MoneySize.Large, showCurrency = false)
                Text(
                    text = "/ ",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MoneyText(milliJod = targetMilliJod, size = MoneySize.Medium, showCurrency = true,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Sparkline(
                dailySpendMilliJod = dailySpend,
                targetMilliJod = targetMilliJod,
                projectedMilliJod = projectedMilliJod,
                accessibilityLabel = stringResource(
                    R.string.home_summary_chart_cd,
                    spentMilliJod / 1000.0,
                    targetMilliJod / 1000.0,
                ),
            )
        }
    }
}
