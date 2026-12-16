package com.anasexpenses.budget.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * One bottom-nav item. The accessibility label for the icon is non-nullable —
 * this is a typed enforcement of the cross-cutting policy that every Icon
 * carries a contentDescription.
 */
@Immutable
data class BudgetNavItem(
    val icon: ImageVector,
    val iconContentDescription: String,
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * App-level bottom navigation. Material 3 [NavigationBar] with a typed item list
 * that prevents `contentDescription = null` regressions on the nav icons.
 */
@Composable
fun BudgetBottomNav(
    items: List<BudgetNavItem>,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    NavigationBar(
        modifier = modifier,
        containerColor = cs.surface,
        tonalElevation = 0.dp,
    ) {
        for (item in items) {
            NavigationBarItem(
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.iconContentDescription,
                    )
                },
                label = { Text(item.label) },
                selected = item.selected,
                onClick = item.onClick,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = cs.primary,
                    selectedTextColor = cs.primary,
                    indicatorColor = cs.primaryContainer,
                    unselectedIconColor = cs.onSurfaceVariant,
                    unselectedTextColor = cs.onSurfaceVariant,
                ),
            )
        }
    }
}
