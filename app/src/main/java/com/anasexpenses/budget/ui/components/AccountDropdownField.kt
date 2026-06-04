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
import com.anasexpenses.budget.data.local.entity.AccountEntity

/**
 * Read-only dropdown that picks an Account by id. Selecting id `0L` is treated as "no
 * selection"; callers decide whether to disallow that state.
 */
@Composable
fun AccountDropdownField(
    accounts: List<AccountEntity>,
    selectedAccountId: Long,
    onAccountIdChange: (Long) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    excludeAccountId: Long? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = remember(accounts, excludeAccountId) {
        if (excludeAccountId == null) accounts else accounts.filter { it.id != excludeAccountId }
    }
    val valueText = options.find { it.id == selectedAccountId }?.name.orEmpty()
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = valueText,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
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
            options.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.name) },
                    onClick = {
                        onAccountIdChange(a.id)
                        expanded = false
                    },
                )
            }
        }
    }
}
