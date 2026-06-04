package com.anasexpenses.budget.ui.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.anasexpenses.budget.data.local.entity.AccountKind
import com.anasexpenses.budget.domain.money.formatJodFromMilli
import com.anasexpenses.budget.ui.theme.LocalSpacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AccountEditScreen(
    onNavigateUp: () -> Unit = {},
    onSaved: () -> Unit = {},
    viewModel: AccountEditViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val unmappedSuggestions by viewModel.unmappedSuggestions.collectAsStateWithLifecycle()
    val s = LocalSpacing.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(AccountKind.BANK) }
    var openingBalanceText by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf(false) }
    var openingError by remember { mutableStateOf(false) }
    var identifierText by remember { mutableStateOf("") }
    var identifierError by remember { mutableStateOf<Int?>(null) }
    var deleteConfirmOpen by remember { mutableStateOf(false) }
    /** Identifiers queued in create mode, flushed on save. Unused once the account exists. */
    val pendingIdentifiers = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    val ready = state as? AccountEditUiState.Ready
    LaunchedEffect(ready?.entity?.id) {
        ready?.entity?.let { e ->
            name = e.name
            kind = e.kind
            openingBalanceText = if (e.openingBalanceMilliJod > 0L) {
                formatJodFromMilli(e.openingBalanceMilliJod)
            } else {
                ""
            }
        }
    }

    val title = if (viewModel.accountId <= 0L) {
        stringResource(R.string.account_add_title)
    } else {
        stringResource(R.string.account_edit_title)
    }

    val inUseIdentifierMsg = stringResource(R.string.account_identifier_in_use)
    val deleteBlockedMsg = stringResource(R.string.account_delete_blocked_default)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.icon_back))
                    }
                },
                actions = {
                    if (viewModel.accountId > 0L && ready?.isDefaultCashAccount == false) {
                        IconButton(onClick = { deleteConfirmOpen = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.account_delete_confirm))
                        }
                    }
                },
            )
        },
    ) { padding ->
        when (state) {
            AccountEditUiState.Loading -> { /* one-frame loading */ }
            AccountEditUiState.NotFound -> {
                Column(modifier = Modifier.padding(padding).padding(s.lg)) {
                    Text(stringResource(R.string.account_name_invalid))
                }
            }
            is AccountEditUiState.Ready -> {
                val ui = state as AccountEditUiState.Ready
                Column(
                    modifier = Modifier
                        .padding(padding)
                        .padding(s.lg)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(s.md),
                ) {
                    Text(
                        text = stringResource(R.string.account_kind_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(s.sm),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AccountKindChip(
                            label = stringResource(R.string.account_kind_bank),
                            selected = kind == AccountKind.BANK,
                            onClick = { kind = AccountKind.BANK },
                        )
                        AccountKindChip(
                            label = stringResource(R.string.account_kind_card),
                            selected = kind == AccountKind.CARD,
                            onClick = { kind = AccountKind.CARD },
                        )
                        AccountKindChip(
                            label = stringResource(R.string.account_kind_cash),
                            selected = kind == AccountKind.CASH,
                            onClick = { kind = AccountKind.CASH },
                        )
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; nameError = false },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.account_name_label)) },
                        isError = nameError,
                        supportingText = if (nameError) {
                            { Text(stringResource(R.string.account_name_invalid)) }
                        } else null,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = openingBalanceText,
                        onValueChange = { openingBalanceText = it; openingError = false },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.account_opening_balance_label)) },
                        supportingText = {
                            Text(
                                if (openingError) stringResource(R.string.account_opening_balance_invalid)
                                else stringResource(R.string.account_opening_balance_help),
                            )
                        },
                        isError = openingError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                    // Identifiers section. In create mode (entity == null) we buffer identifiers
                    // locally and flush them on save; in edit mode we hit the DAO directly. Cash
                    // accounts skip the section entirely (no last4 to track).
                    val saved = ui.entity
                    val showIdentifiers = AccountKind.hasIdentifiers(kind)
                    if (showIdentifiers) {
                        Text(
                            text = stringResource(R.string.account_identifiers_label),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.account_identifiers_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        // Render: persisted identifiers (edit mode) OR pending buffer (create mode).
                        if (saved != null) {
                            ui.identifiers.forEach { id ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(text = "*${id.identifier}", modifier = Modifier.weight(1f))
                                    TextButton(onClick = { viewModel.deleteIdentifier(id.id) }) {
                                        Text(stringResource(R.string.account_delete_confirm))
                                    }
                                }
                            }
                            if (ui.identifiers.isEmpty()) {
                                Text(
                                    stringResource(R.string.account_no_identifiers),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            pendingIdentifiers.forEach { p ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(text = "*$p", modifier = Modifier.weight(1f))
                                    TextButton(onClick = { pendingIdentifiers.remove(p) }) {
                                        Text(stringResource(R.string.account_delete_confirm))
                                    }
                                }
                            }
                        }
                        if (unmappedSuggestions.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.account_identifier_suggestions_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(s.sm),
                                verticalArrangement = Arrangement.spacedBy(s.xs),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                val alreadyPending = pendingIdentifiers.toSet()
                                unmappedSuggestions.filter { it !in alreadyPending }.forEach { suggestion ->
                                    AssistChip(
                                        onClick = {
                                            identifierText = suggestion
                                            identifierError = null
                                        },
                                        label = { Text("*$suggestion") },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = identifierText,
                            onValueChange = { identifierText = it.filter { ch -> ch.isDigit() }.take(4); identifierError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.account_identifier_input_label)) },
                            isError = identifierError != null,
                            supportingText = identifierError?.let { res -> { Text(stringResource(res)) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                        OutlinedButton(
                            onClick = {
                                if (saved != null) {
                                    viewModel.addIdentifier(saved.id, identifierText) { result ->
                                        handleAddResult(
                                            result,
                                            inUseMsg = inUseIdentifierMsg,
                                            onSuccess = { identifierText = ""; identifierError = null },
                                            setError = { identifierError = it },
                                            snackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                        )
                                    }
                                } else {
                                    val candidate = identifierText
                                    if (candidate in pendingIdentifiers) {
                                        identifierError = R.string.account_identifier_in_use
                                        return@OutlinedButton
                                    }
                                    viewModel.validatePendingIdentifier(candidate) { result ->
                                        handleAddResult(
                                            result,
                                            inUseMsg = inUseIdentifierMsg,
                                            onSuccess = {
                                                pendingIdentifiers.add(candidate)
                                                identifierText = ""
                                                identifierError = null
                                            },
                                            setError = { identifierError = it },
                                            snackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.account_add_identifier)) }
                    }

                    Button(
                        onClick = {
                            viewModel.save(name, kind, openingBalanceText, pendingIdentifiers.toList()) { result ->
                                when (result) {
                                    is AccountSaveResult.Success -> {
                                        scope.launch { onSaved() }
                                    }
                                    AccountSaveResult.InvalidName -> nameError = true
                                    AccountSaveResult.InvalidOpeningBalance -> openingError = true
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }

    if (deleteConfirmOpen) {
        val ui = state as? AccountEditUiState.Ready
        val nameForBody = ui?.entity?.name.orEmpty()
        AlertDialog(
            onDismissRequest = { deleteConfirmOpen = false },
            title = { Text(stringResource(R.string.account_delete_title)) },
            text = { Text(stringResource(R.string.account_delete_body, nameForBody)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmOpen = false
                        viewModel.delete { ok ->
                            if (ok) onNavigateUp()
                            else scope.launch { snackbarHostState.showSnackbar(deleteBlockedMsg) }
                        }
                    },
                ) { Text(stringResource(R.string.account_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

private fun handleAddResult(
    result: IdentifierAddResult,
    inUseMsg: String,
    onSuccess: () -> Unit,
    setError: (Int) -> Unit,
    snackbar: (String) -> Unit,
) {
    when (result) {
        IdentifierAddResult.Success -> onSuccess()
        IdentifierAddResult.InvalidFormat -> setError(R.string.account_identifier_invalid)
        IdentifierAddResult.AlreadyInUse -> {
            setError(R.string.account_identifier_in_use)
            snackbar(inUseMsg)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountKindChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(),
    )
}
