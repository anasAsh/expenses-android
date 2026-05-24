package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.ui.theme.LocalSpacing

enum class StatusPillTone { Caution, Danger, Success, Info }

@Immutable
private data class PillColors(val container: Color, val onContainer: Color)

@Composable
private fun toneColors(tone: StatusPillTone): PillColors {
    val cs = MaterialTheme.colorScheme
    return when (tone) {
        StatusPillTone.Caution -> PillColors(cs.tertiaryContainer, cs.onTertiaryContainer)
        StatusPillTone.Danger  -> PillColors(cs.errorContainer, cs.onErrorContainer)
        StatusPillTone.Success -> PillColors(cs.secondaryContainer, cs.onSecondaryContainer)
        StatusPillTone.Info    -> PillColors(cs.primaryContainer, cs.onPrimaryContainer)
    }
}

/**
 * Compact label with a tone (caution / danger / success / info) and an optional
 * leading icon. Color is never the only signal — every pill carries text.
 */
@Composable
fun StatusPill(
    label: String,
    tone: StatusPillTone,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    iconContentDescription: String? = null,
) {
    val s = LocalSpacing.current
    val colors = toneColors(tone)
    Row(
        modifier = modifier
            .background(colors.container, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = s.sm, vertical = s.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(s.xs),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = iconContentDescription,
                tint = colors.onContainer,
                modifier = Modifier.padding(end = 0.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onContainer,
        )
    }
}
