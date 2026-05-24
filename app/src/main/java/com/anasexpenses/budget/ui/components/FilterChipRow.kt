package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import com.anasexpenses.budget.ui.theme.LocalSpacing

@Immutable
data class BudgetFilterChip(
    val key: String,
    val label: String,
    val badgeCount: Int = 0,
)

/**
 * Horizontally scrollable chip row. Use for filter sets where users pick one
 * value out of many.
 */
@Composable
fun FilterChipRow(
    chips: List<BudgetFilterChip>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(s.sm),
        contentPadding = PaddingValues(horizontal = s.lg),
    ) {
        items(chips, key = { it.key }) { chip ->
            FilterChip(
                selected = chip.key == selectedKey,
                onClick = { onSelect(chip.key) },
                label = {
                    if (chip.badgeCount > 0) {
                        BadgedBox(badge = { Badge { Text(chip.badgeCount.toString()) } }) {
                            Text(chip.label)
                        }
                    } else {
                        Text(chip.label)
                    }
                },
            )
        }
    }
}
