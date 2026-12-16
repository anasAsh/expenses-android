package com.anasexpenses.budget.ui.transactions

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.ui.components.BudgetEmptyState
import com.anasexpenses.budget.ui.components.BudgetFilterChip
import com.anasexpenses.budget.ui.components.CategoryDropdownField
import com.anasexpenses.budget.ui.components.FilterChipRow
import com.anasexpenses.budget.ui.components.TransactionDayCard
import com.anasexpenses.budget.ui.theme.LocalSpacing
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TransactionsScreen(
    modifier: Modifier = Modifier,
    onEditTransaction: (Long) -> Unit = {},
    onNavigateUp: () -> Unit = {},
    initialFilter: String? = null,
    viewModel: TransactionsViewModel = hiltViewModel(),
) {
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val selectedCycle by viewModel.selectedCycle.collectAsStateWithLifecycle()
    val filterCategoryId = viewModel.filterCategoryId
    val filterAccountId = viewModel.filterAccountId
    val filterCategoryName =
        filterCategoryId?.let { fid -> categories.find { it.id == fid }?.name }
    val filterAccountName =
        filterAccountId?.let { aid -> accounts.find { it.id == aid }?.name }
    val accountNamesById = remember(accounts) { accounts.associate { it.id to it.name } }
    val categoryNamesById = remember(categories) { categories.associate { it.id to it.name } }

    var manualOpen by remember { mutableStateOf(false) }
    var manualMerchant by remember { mutableStateOf("") }
    var manualAmount by remember { mutableStateOf("") }
    var manualCategoryId by remember { mutableLongStateOf(-1L) }
    val cycleDateFormatter = remember {
        DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val manualParseFailedMessage = stringResource(R.string.manual_entry_parse_failed)

    var search by remember { mutableStateOf("") }
    var chip by remember { mutableStateOf(if (initialFilter == "needs") "needs" else "all") }
    val s = LocalSpacing.current

    val needsReviewCount = remember(transactions) {
        transactions.count {
            it.status != TxStatus.DISMISSED &&
                it.transferAccountId == null &&
                (it.status == TxStatus.NEEDS_REVIEW || it.categoryId == null)
        }
    }

    val visibleTransactions by remember(transactions, search, chip) {
        derivedStateOf {
            transactions.asSequence()
                .filter { t ->
                    when (chip) {
                        "needs" -> t.status != TxStatus.DISMISSED &&
                            t.transferAccountId == null &&
                            (t.status == TxStatus.NEEDS_REVIEW || t.categoryId == null)
                        else -> true
                    }
                }
                .filter { t ->
                    val q = search.trim()
                    if (q.isEmpty()) true
                    else t.merchant.contains(q, ignoreCase = true)
                }
                .toList()
        }
    }

    val grouped by remember(visibleTransactions) {
        derivedStateOf { groupByDay(visibleTransactions) }
    }

    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val dayHeaderFormatter = remember(locale) {
        DateTimeFormatter.ofPattern("EEEE, d MMM", locale)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (filterCategoryId != null || filterAccountId != null) {
                val title = when {
                    filterCategoryName != null -> stringResource(R.string.transactions_category_filter, filterCategoryName)
                    filterAccountName != null -> stringResource(R.string.transactions_account_filter, filterAccountName)
                    else -> stringResource(R.string.transactions_title)
                }
                TopAppBar(
                    title = {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateUp) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_navigate_up),
                            )
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                onClick = {
                    manualCategoryId = filterCategoryId ?: -1L
                    manualMerchant = ""
                    manualAmount = ""
                    manualOpen = true
                },
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.manual_entry_add))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (filterCategoryId == null && filterAccountId == null) {
                Text(
                    stringResource(R.string.transactions_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = s.lg, vertical = s.md),
                )
            }

            // Search field.
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                label = { Text(stringResource(R.string.transactions_search_label)) },
                placeholder = { Text(stringResource(R.string.transactions_search_hint)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = s.lg),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )

            Spacer(modifier = Modifier.height(s.sm))

            // Filter chips.
            FilterChipRow(
                chips = listOf(
                    BudgetFilterChip(
                        key = "all",
                        label = stringResource(R.string.transactions_chip_all),
                    ),
                    BudgetFilterChip(
                        key = "needs",
                        label = stringResource(R.string.transactions_chip_needs_review),
                        badgeCount = needsReviewCount,
                    ),
                ),
                selectedKey = chip,
                onSelect = { chip = it },
            )

            Spacer(modifier = Modifier.height(s.sm))

            // List or empty state.
            if (grouped.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BudgetEmptyState(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        iconContentDescription = "",
                        title = stringResource(R.string.transactions_empty_title),
                        body = stringResource(R.string.transactions_empty_body),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(s.sm),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = s.lg,
                        end = s.lg,
                        top = s.sm,
                        bottom = 88.dp,
                    ),
                ) {
                    grouped.forEach { (day, txns) ->
                        stickyHeader(key = "header-${day}") {
                            DayHeader(
                                day = day,
                                formatter = dayHeaderFormatter,
                                todayLabel = stringResource(R.string.transactions_day_today),
                                yesterdayLabel = stringResource(R.string.transactions_day_yesterday),
                            )
                        }
                        item(key = "card-${day}") {
                            TransactionDayCard(
                                transactions = txns,
                                onTransactionClick = onEditTransaction,
                                categoryNamesById = categoryNamesById,
                                accountNamesById = accountNamesById,
                            )
                        }
                    }
                }
            }
        }
    }

    if (manualOpen) {
        AlertDialog(
            onDismissRequest = { manualOpen = false },
            title = { Text(stringResource(R.string.manual_entry_add)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    val cycleLabel = selectedCycle?.let {
                        val start = java.time.LocalDate.ofEpochDay(it.startEpochDay).format(cycleDateFormatter)
                        val end = java.time.LocalDate.ofEpochDay(it.endEpochDay).format(cycleDateFormatter)
                        "$start – $end"
                    } ?: ""
                    Text(
                        text = stringResource(R.string.category_edit_cycle_line, cycleLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(s.sm))
                    OutlinedTextField(
                        value = manualMerchant,
                        onValueChange = { manualMerchant = it },
                        label = { Text(stringResource(R.string.manual_entry_merchant_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = manualAmount,
                        onValueChange = { manualAmount = it },
                        label = { Text(stringResource(R.string.manual_entry_amount_label)) },
                        supportingText = { Text(stringResource(R.string.manual_entry_amount_help)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CategoryDropdownField(
                        categories = categories,
                        selectedCategoryId = manualCategoryId,
                        onCategoryIdChange = { manualCategoryId = it },
                        label = stringResource(R.string.assign_category_title),
                        includeUnassigned = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cat = manualCategoryId.takeIf { it > 0L }
                        viewModel.insertManualEntry(manualMerchant, manualAmount, cat) { ok ->
                            if (ok) {
                                manualOpen = false
                                manualMerchant = ""
                                manualAmount = ""
                                manualCategoryId = -1L
                            } else {
                                scope.launch {
                                    snackbarHostState.showSnackbar(message = manualParseFailedMessage)
                                }
                            }
                        }
                    },
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { manualOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

}

@Composable
private fun DayHeader(
    day: LocalDate,
    formatter: DateTimeFormatter,
    todayLabel: String,
    yesterdayLabel: String,
) {
    val today = remember { LocalDate.now() }
    val text = when (day) {
        today -> todayLabel
        today.minusDays(1) -> yesterdayLabel
        else -> day.format(formatter)
    }
    val s = LocalSpacing.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Opaque so rows don't show through the sticky header as they scroll under it.
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = s.xs, vertical = s.xs),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
