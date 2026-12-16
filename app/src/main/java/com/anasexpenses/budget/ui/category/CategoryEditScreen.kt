package com.anasexpenses.budget.ui.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.domain.money.formatJodFromMilli
import com.anasexpenses.budget.ui.components.BudgetButton
import com.anasexpenses.budget.ui.components.BudgetModalBottomSheet
import com.anasexpenses.budget.ui.components.DiscardConfirmDialog
import com.anasexpenses.budget.ui.theme.LocalSpacing
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryEditScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CategoryEditViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val monthFormatter = remember {
        DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
    }

    when (val state = uiState) {
        CategoryEditUiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        CategoryEditUiState.NotFound -> {
            // Render as a sheet too — uses the same dismissal contract.
            BudgetModalBottomSheet(onDismissRequest = onClose, modifier = modifier) {
                val s = LocalSpacing.current
                Column(
                    modifier = Modifier.padding(horizontal = s.lg).padding(bottom = s.lg),
                    verticalArrangement = Arrangement.spacedBy(s.md),
                ) {
                    Text(
                        stringResource(R.string.category_edit_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        stringResource(R.string.category_edit_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
        is CategoryEditUiState.Ready -> {
            CategoryEditForm(
                modifier = modifier,
                initial = state.entity,
                monthFormatter = monthFormatter,
                viewModel = viewModel,
                onClose = onClose,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryEditForm(
    modifier: Modifier,
    initial: CategoryEntity,
    monthFormatter: DateTimeFormatter,
    viewModel: CategoryEditViewModel,
    onClose: () -> Unit,
) {
    val cycleLabel = remember(initial.cycleId) { "#${initial.cycleId}" }

    var nameText by remember(initial.id) { mutableStateOf(initial.name) }
    var targetText by remember(initial.id) {
        mutableStateOf(formatJodFromMilli(initial.monthlyTargetMilliJod))
    }
    var excluded by remember(initial.id) { mutableStateOf(initial.excludedFromSpend) }
    var nameError by remember { mutableStateOf(false) }
    var targetError by remember { mutableStateOf(false) }
    var duplicateError by remember { mutableStateOf(false) }
    var discardOpen by remember { mutableStateOf(false) }

    val isDirty = nameText != initial.name ||
        targetText != formatJodFromMilli(initial.monthlyTargetMilliJod) ||
        excluded != initial.excludedFromSpend

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val s = LocalSpacing.current

    fun closeSheet() {
        scope.launch {
            sheetState.hide()
            onClose()
        }
    }

    BudgetModalBottomSheet(
        onDismissRequest = {
            if (isDirty) discardOpen = true else closeSheet()
        },
        modifier = modifier,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = s.lg)
                .padding(bottom = s.lg)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(s.md),
        ) {
            Text(
                stringResource(R.string.category_edit_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(R.string.category_edit_cycle_line, cycleLabel),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it
                    duplicateError = false
                    nameError = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.category_name_label)) },
                singleLine = true,
                isError = duplicateError || nameError,
                supportingText = when {
                    duplicateError -> {
                        { Text(stringResource(R.string.category_duplicate_name)) }
                    }
                    nameError -> {
                        { Text(stringResource(R.string.category_name_invalid)) }
                    }
                    else -> null
                },
            )
            OutlinedTextField(
                value = targetText,
                onValueChange = {
                    targetText = it
                    targetError = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.category_target_jod_label)) },
                supportingText = if (targetError) {
                    { Text(stringResource(R.string.category_target_invalid)) }
                } else null,
                isError = targetError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.category_excluded_label),
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = excluded, onCheckedChange = { excluded = it })
            }
            BudgetButton(
                label = stringResource(R.string.category_edit_save),
                onClick = {
                    viewModel.save(nameText, targetText, excluded) { result ->
                        when (result) {
                            CategoryEditSaveResult.Success -> closeSheet()
                            CategoryEditSaveResult.InvalidName -> nameError = true
                            CategoryEditSaveResult.InvalidAmount -> targetError = true
                            CategoryEditSaveResult.DuplicateName -> duplicateError = true
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (discardOpen) {
        DiscardConfirmDialog(
            onDiscard = {
                discardOpen = false
                closeSheet()
            },
            onCancel = { discardOpen = false },
        )
    }
}
