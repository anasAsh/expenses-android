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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasexpenses.budget.R
import com.anasexpenses.budget.domain.money.formatJodDisplay
import com.anasexpenses.budget.ui.components.StatusPill
import com.anasexpenses.budget.ui.components.StatusPillTone
import com.anasexpenses.budget.ui.theme.LocalSpacing
import com.anasexpenses.budget.ui.theme.TABULAR_FIGURES

/**
 * Home hero: what has been spent this cycle against the budget, as one large figure, a
 * progress bar, and what is left. [dayOfCycle] is null when today is outside the cycle.
 */
@Composable
fun SummaryTile(
    spentMilliJod: Long,
    targetMilliJod: Long,
    projectedMilliJod: Long,
    dayOfCycle: Int?,
    daysInCycle: Int,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    val cs = MaterialTheme.colorScheme
    val onPace = projectedMilliJod == Long.MIN_VALUE ||
        targetMilliJod <= 0L ||
        projectedMilliJod * 100L < targetMilliJod * 110L
    val hasTarget = targetMilliJod > 0L
    val fraction = if (hasTarget) (spentMilliJod.toFloat() / targetMilliJod).coerceIn(0f, 1f) else 0f
    val remaining = targetMilliJod - spentMilliJod
    val barColor = when {
        hasTarget && spentMilliJod > targetMilliJod -> cs.error
        hasTarget && spentMilliJod * 100L >= targetMilliJod * 85L -> cs.tertiary
        else -> cs.primary
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cs.surface, contentColor = cs.onSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .padding(s.xl)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(s.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.home_summary_tile_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant,
                )
                StatusPill(
                    label = stringResource(
                        if (onPace) R.string.home_summary_on_pace
                        else R.string.home_summary_over_pace,
                    ),
                    tone = if (onPace) StatusPillTone.Success else StatusPillTone.Caution,
                )
            }

            Column {
                HeroAmount(spentMilliJod)
                if (hasTarget) {
                    Text(
                        stringResource(R.string.home_summary_of_target, formatJodDisplay(targetMilliJod)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            if (hasTarget) {
                val barDescription = stringResource(
                    R.string.home_summary_chart_cd,
                    spentMilliJod / 1000.0,
                    targetMilliJod / 1000.0,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(cs.surfaceContainerHigh)
                        .semantics { contentDescription = barDescription },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(barColor),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (remaining >= 0L) {
                            stringResource(R.string.home_summary_left, formatJodDisplay(remaining))
                        } else {
                            stringResource(R.string.home_summary_over, formatJodDisplay(-remaining))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (remaining >= 0L) cs.onSurface else cs.error,
                    )
                    if (dayOfCycle != null) {
                        Text(
                            stringResource(R.string.home_summary_day_of, dayOfCycle, daysInCycle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Text(
                    stringResource(R.string.home_month_budget_no_targets),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

/** `235` large, `.410 JOD` small beside it; kept LTR so the figure doesn't reorder in Arabic. */
@Composable
private fun HeroAmount(milliJod: Long) {
    val cs = MaterialTheme.colorScheme
    val full = formatJodDisplay(milliJod)
    val whole = full.substringBefore('.')
    val fractionPart = full.substringAfter('.', "000")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = buildAnnotatedString {
                append(whole)
                withStyle(SpanStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)) {
                    append(".$fractionPart JOD")
                }
            },
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 44.sp,
                lineHeight = 52.sp,
                letterSpacing = (-1).sp,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = cs.onSurface,
            maxLines = 1,
        )
    }
}
