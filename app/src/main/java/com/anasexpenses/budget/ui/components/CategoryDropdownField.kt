package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.CategoryEntity

/**
 * Read-only dropdown that picks a category from a list, with an optional
 * "Unassigned" entry mapped to id `-1L`.
 */
@Composable
fun CategoryDropdownField(
    categories: List<CategoryEntity>,
    selectedCategoryId: Long,
    onCategoryIdChange: (Long) -> Unit,
    label: String,
    includeUnassigned: Boolean,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val unassignedLabel = stringResource(R.string.transaction_unassigned)
    val pickLabel = stringResource(R.string.transactions_category_pick)
    val valueText = when {
        includeUnassigned && selectedCategoryId <= 0L -> unassignedLabel
        selectedCategoryId > 0L -> categories.find { it.id == selectedCategoryId }?.name.orEmpty()
        else -> ""
    }
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = valueText,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = if (!includeUnassigned && selectedCategoryId <= 0L) {
                { Text(pickLabel) }
            } else {
                null
            },
            trailingIcon = {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = stringResource(R.string.icon_dropdown),
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            if (includeUnassigned) {
                DropdownMenuItem(
                    text = { Text(unassignedLabel) },
                    onClick = {
                        onCategoryIdChange(-1L)
                        expanded = false
                    },
                )
            }
            categories.forEach { c ->
                DropdownMenuItem(
                    text = { Text(c.name) },
                    onClick = {
                        onCategoryIdChange(c.id)
                        expanded = false
                    },
                )
            }
        }
    }
}
