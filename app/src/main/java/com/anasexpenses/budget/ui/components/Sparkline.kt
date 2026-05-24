package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Daily burn-down sparkline. Plots cumulative spend across the cycle with an
 * optional dashed predictive overlay.
 *
 * @param dailySpendMilliJod indexed by day of cycle (day 0 = first day of cycle)
 * @param projectedMilliJod projected month-end spend; pass [Long.MIN_VALUE] to hide
 * @param targetMilliJod cycle target; used to scale the y-axis
 * @param accessibilityLabel human-readable summary for TalkBack
 */
@Composable
fun Sparkline(
    dailySpendMilliJod: List<Long>,
    targetMilliJod: Long,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    projectedMilliJod: Long = Long.MIN_VALUE,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val areaColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    val projectedColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        if (dailySpendMilliJod.isEmpty()) return@Canvas
        val days = dailySpendMilliJod.size
        // Build cumulative series so the line monotonically rises during a cycle.
        val cumulative = LongArray(days)
        var running = 0L
        for (i in 0 until days) { running += dailySpendMilliJod[i]; cumulative[i] = running }

        val maxValue = maxOf(targetMilliJod, cumulative.lastOrNull() ?: 0L, 1L)
        val w = size.width
        val h = size.height
        val padTop = 4f
        val padBottom = 6f
        val plotH = (h - padTop - padBottom).coerceAtLeast(1f)

        fun x(day: Int): Float = if (days <= 1) 0f else day * (w / (days - 1).toFloat())
        fun y(value: Long): Float = padTop + plotH - (value.toFloat() / maxValue.toFloat()) * plotH

        // Grid: target line.
        if (targetMilliJod > 0L) {
            val targetY = y(targetMilliJod)
            drawLine(
                color = gridColor,
                start = Offset(0f, targetY),
                end = Offset(w, targetY),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)),
            )
        }

        // Area fill under the line.
        val areaPath = Path().apply {
            moveTo(0f, h - padBottom)
            for (i in 0 until days) {
                lineTo(x(i), y(cumulative[i]))
            }
            lineTo(x(days - 1), h - padBottom)
            close()
        }
        drawPath(areaPath, areaColor)

        // The cumulative line itself.
        val linePath = Path().apply {
            moveTo(x(0), y(cumulative[0]))
            for (i in 1 until days) lineTo(x(i), y(cumulative[i]))
        }
        drawPath(linePath, lineColor, style = Stroke(width = 2f))

        // "Today" emphasis dot at the last filled point.
        drawCircle(
            color = lineColor,
            radius = 4f,
            center = Offset(x(days - 1), y(cumulative.last())),
        )

        // Projected month-end overlay (dashed line from today to last day of cycle).
        if (projectedMilliJod != Long.MIN_VALUE && projectedMilliJod > cumulative.last()) {
            val projectedY = y(projectedMilliJod)
            drawLine(
                color = projectedColor,
                start = Offset(x(days - 1), y(cumulative.last())),
                end = Offset(w, projectedY),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
            )
        }
    }
}
