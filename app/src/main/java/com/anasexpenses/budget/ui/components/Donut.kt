package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Immutable
data class DonutSlice(
    val label: String,
    val valueMilliJod: Long,
    val color: Color,
)

/**
 * Compact category-share donut. Shows up to 5 slices + an "Other" bucket.
 * Empty data → renders an empty ring as a placeholder.
 */
@Composable
fun Donut(
    slices: List<DonutSlice>,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
) {
    val ringColor = MaterialTheme.colorScheme.outlineVariant
    val total = slices.sumOf { it.valueMilliJod }.coerceAtLeast(1L)

    Canvas(
        modifier = modifier
            .size(96.dp)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val stroke = 12f
        val pad = stroke / 2f
        val rect = androidx.compose.ui.geometry.Rect(
            offset = Offset(pad, pad),
            size = Size(size.width - 2 * pad, size.height - 2 * pad),
        )

        if (slices.isEmpty()) {
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = rect.topLeft,
                size = rect.size,
                style = Stroke(width = stroke),
            )
            return@Canvas
        }

        var startAngle = -90f
        for (slice in slices) {
            val sweep = (slice.valueMilliJod.toFloat() / total.toFloat()) * 360f
            if (sweep <= 0f) continue
            drawArc(
                color = slice.color,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = rect.topLeft,
                size = rect.size,
                style = Stroke(width = stroke),
            )
            startAngle += sweep
        }
    }
}
