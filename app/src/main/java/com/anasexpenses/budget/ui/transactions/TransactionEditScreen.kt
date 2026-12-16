package com.anasexpenses.budget.ui.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.domain.money.formatJodFromMilli
import com.anasexpenses.budget.ui.components.AccountDropdownField
import com.anasexpenses.budget.ui.components.CategoryDropdownField
import com.anasexpenses.budget.ui.components.BudgetButton
import com.anasexpenses.budget.ui.components.BudgetDestructiveTextButton
import com.anasexpenses.budget.ui.components.BudgetModalBottomSheet
import com.anasexpenses.budget.ui.components.DiscardConfirmDialog
import com.anasexpenses.budget.ui.theme.LocalSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TransactionEditViewModel = hiltViewModel(),
) {
    val entity by viewModel.transaction.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val backApplyCount by viewModel.backApplyCandidateCount.collectAsStateWithLifecycle()

    if (entity == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val initial = entity!!
    val iso = remember { DateTimeFormatter.ISO_LOCAL_DATE }
    var merchantText by remember(initial.id) { mutableStateOf(initial.merchant) }
    var amountText by remember(initial.id) {
        mutableStateOf(formatJodFromMilli(initial.amountMilliJod))
    }
    var dateText by remember(initial.id) {
        mutableStateOf(LocalDate.ofEpochDay(initial.dateEpochDay).format(iso))
    }
    var isRefund by remember(initial.id) { mutableStateOf(initial.isRefund) }
    var dismissed by remember(initial.id) { mutableStateOf(initial.status == TxStatus.DISMISSED) }
    var categoryId by remember(initial.id) { mutableLongStateOf(initial.categoryId ?: -1L) }
    var accountId by remember(initial.id) { mutableLongStateOf(initial.accountId ?: 0L) }
    var transferAccountId by remember(initial.id) { mutableLongStateOf(initial.transferAccountId ?: 0L) }
    val identifierAlreadyMapped = remember(initial.id, initial.accountId, initial.cardLast4) {
        initial.accountId != null && !initial.cardLast4.isNullOrEmpty()
    }
    val canRemember = !initial.cardLast4.isNullOrEmpty()
    var rememberIdentifier by remember(initial.id) { mutableStateOf(canRemember && !identifierAlreadyMapped) }
    var backApplyToSiblings by remember(initial.id) { mutableStateOf(false) }
    var rememberCategoryRule by remember(initial.id) { mutableStateOf(initial.categoryId == null) }
    var backApplyCategoryToSiblings by remember(initial.id) { mutableStateOf(false) }
    val categoryBackApplyCount by viewModel.categoryBackApplyCandidateCount.collectAsStateWithLifecycle()
    var fieldError by remember { mutableStateOf(false) }
    var deleteConfirmOpen by remember { mutableStateOf(false) }
    var datePickerOpen by remember { mutableStateOf(false) }
    var discardOpen by remember { mutableStateOf(false) }

    val isTransfer = transferAccountId > 0L

    val isDirty = merchantText != initial.merchant ||
        amountText != formatJodFromMilli(initial.amountMilliJod) ||
        dateText != LocalDate.ofEpochDay(initial.dateEpochDay).format(iso) ||
        isRefund != initial.isRefund ||
        dismissed != (initial.status == TxStatus.DISMISSED) ||
        categoryId != (initial.categoryId ?: -1L) ||
        accountId != (initial.accountId ?: 0L) ||
        transferAccountId != (initial.transferAccountId ?: 0L)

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
                stringResource(R.string.transaction_edit_title),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                value = merchantText,
                onValueChange = { merchantText = it; fieldError = false },
                label = { Text(stringResource(R.string.transaction_edit_merchant)) },
                singleLine = false,
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it; fieldError = false },
                label = { Text(stringResource(R.string.transaction_edit_amount_jod)) },
                isError = fieldError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            // Read-only field: any tap opens the calendar, so the date can't be mistyped.
            val dateInteraction = remember { MutableInteractionSource() }
            LaunchedEffect(dateInteraction) {
                dateInteraction.interactions.collect { if (it is PressInteraction.Release) datePickerOpen = true }
            }
            OutlinedTextField(
                value = dateText,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.transaction_edit_date)) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.DateRange,
                        contentDescription = stringResource(R.string.transaction_edit_pick_date),
                    )
                },
                interactionSource = dateInteraction,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.transaction_edit_refund), modifier = Modifier.weight(1f))
                Switch(checked = isRefund, onCheckedChange = { isRefund = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.transaction_edit_dismissed), modifier = Modifier.weight(1f))
                Switch(checked = dismissed, onCheckedChange = { dismissed = it })
            }
            if (!FeatureFlags.ACCOUNTS_ENABLED) {
                // Accounts are off: no account or card-linking controls.
            } else if (accounts.isEmpty()) {
                Text(
                    stringResource(R.string.transaction_edit_no_accounts_yet),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                AccountDropdownField(
                    accounts = accounts,
                    selectedAccountId = if (accountId > 0L) accountId else 0L,
                    onAccountIdChange = { accountId = it },
                    label = stringResource(R.string.transaction_edit_account_label),
                )
                if (isTransfer) {
                    AccountDropdownField(
                        accounts = accounts,
                        selectedAccountId = transferAccountId,
                        onAccountIdChange = { transferAccountId = it },
                        label = stringResource(R.string.transaction_edit_transfer_destination_label),
                        excludeAccountId = accountId.takeIf { it > 0L },
                    )
                }
                if (canRemember) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = rememberIdentifier,
                            onCheckedChange = { rememberIdentifier = it },
                        )
                        Text(
                            stringResource(R.string.transaction_edit_account_remember),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { rememberIdentifier = !rememberIdentifier },
                        )
                    }
                }
                if (canRemember && backApplyCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = backApplyToSiblings,
                            onCheckedChange = { backApplyToSiblings = it },
                        )
                        Text(
                            stringResource(R.string.transaction_edit_account_back_apply, backApplyCount),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { backApplyToSiblings = !backApplyToSiblings },
                        )
                    }
                }
            }
            if (!isTransfer) {
                CategoryDropdownField(
                    categories = categories,
                    selectedCategoryId = categoryId,
                    onCategoryIdChange = { categoryId = it },
                    label = stringResource(R.string.assign_category_title),
                    includeUnassigned = false,
                )
                // Rule + back-apply controls. Surface them only when the user actually picked a
                // category (categoryId > 0); a noop pick (-1, unchanged) leaves the row alone.
                val categoryChanged = categoryId > 0L && categoryId != (initial.categoryId ?: -1L)
                if (categoryChanged) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = rememberCategoryRule,
                            onCheckedChange = { rememberCategoryRule = it },
                        )
                        Text(
                            stringResource(R.string.rule_create_future),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { rememberCategoryRule = !rememberCategoryRule },
                        )
                    }
                    if (categoryBackApplyCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = backApplyCategoryToSiblings,
                                onCheckedChange = { backApplyCategoryToSiblings = it },
                            )
                            Text(
                                stringResource(R.string.rule_back_apply_month),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { backApplyCategoryToSiblings = !backApplyCategoryToSiblings },
                            )
                        }
                    }
                }
            }
            if (fieldError) {
                Text(
                    stringResource(R.string.category_target_invalid),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            // Save is the one filled action; delete sits below it as a quiet red text button.
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BudgetButton(
                    label = stringResource(R.string.transaction_edit_save),
                    onClick = {
                        viewModel.save(
                            merchantText = merchantText,
                            amountJodText = amountText,
                            dateText = dateText,
                            isRefund = isRefund,
                            dismissed = dismissed,
                            categoryId = categoryId.takeIf { it > 0L },
                            accountId = accountId.takeIf { it > 0L },
                            transferAccountId = transferAccountId.takeIf { it > 0L },
                            rememberIdentifier = rememberIdentifier && canRemember && FeatureFlags.ACCOUNTS_ENABLED,
                            backApplyAccountToSiblings = backApplyToSiblings && canRemember,
                            rememberCategoryRule = rememberCategoryRule,
                            backApplyCategoryToSiblings = backApplyCategoryToSiblings,
                        ) { ok ->
                            if (ok) closeSheet() else fieldError = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                BudgetDestructiveTextButton(
                    label = stringResource(R.string.transaction_delete),
                    onClick = { deleteConfirmOpen = true },
                )
            }
        }
    }

    if (datePickerOpen) {
        val current = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull() ?: LocalDate.now()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = current.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { datePickerOpen = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        // The picker reports the chosen day as UTC midnight.
                        pickerState.selectedDateMillis?.let { millis ->
                            dateText = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().format(iso)
                            fieldError = false
                        }
                        datePickerOpen = false
                    },
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { datePickerOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (deleteConfirmOpen) {
        AlertDialog(
            onDismissRequest = { deleteConfirmOpen = false },
            title = { Text(stringResource(R.string.transaction_delete_title)) },
            text = { Text(stringResource(R.string.transaction_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmOpen = false
                        viewModel.deleteTransaction { ok ->
                            if (ok) closeSheet()
                        }
                    },
                ) {
                    Text(
                        stringResource(R.string.transaction_delete_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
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

