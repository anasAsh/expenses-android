package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.ui.theme.LocalSpacing

/**
 * Visual section grouping inside Settings. A single header label above a
 * `BudgetCard`-style container; each child row is rendered with a thin divider.
 */
@Composable
fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    content: @Composable () -> Unit,
) {
    val s = LocalSpacing.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (destructive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = s.lg, vertical = s.xs),
        )
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(modifier = Modifier.padding(vertical = s.xs)) {
                content()
            }
        }
    }
}

/**
 * A single tappable row inside a [SettingsSection]. Optional leading icon,
 * a label, an optional value (e.g. "25", "Granted"), and an optional trailing
 * `Composable` slot (a `Switch`, a chevron, etc.).
 */
@Composable
fun SettingsRow(
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingIconContentDescription: String? = null,
    value: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    destructive: Boolean = false,
) {
    val s = LocalSpacing.current
    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .let { if (onClick != null) it.then(Modifier.clickableWithRipple(onClick)) else it }
        .padding(horizontal = s.lg, vertical = s.sm)
    val textColor = if (destructive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(s.md),
    ) {
        if (leadingIcon != null) {
            val cs = MaterialTheme.colorScheme
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(if (destructive) cs.errorContainer else cs.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = leadingIconContentDescription,
                    tint = if (destructive) cs.error else cs.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
            modifier = Modifier.weight(1f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(s.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (trailing != null) {
                trailing()
            }
        }
    }
}

/** Optional thin divider between rows in a section. */
@Composable
fun SettingsRowDivider() {
    val s = LocalSpacing.current
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = s.lg),
    )
}

private fun Modifier.clickableWithRipple(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
