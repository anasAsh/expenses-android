package com.anasexpenses.budget.ui.home

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.components.BudgetCard
import com.anasexpenses.budget.ui.components.Coachmark
import com.anasexpenses.budget.ui.components.TransactionDayCard
import com.anasexpenses.budget.ui.permissions.SmsBankPermissionBanner
import com.anasexpenses.budget.ui.theme.LocalSpacing
import com.anasexpenses.budget.ui.tour.FirstLaunchTourViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

/** Bottom space that lets the last list row scroll clear of the FAB. */
private val FabClearance = 88.dp

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onTransactionClick: (Long) -> Unit = {},
    onNeedsReviewClick: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    tourViewModel: FirstLaunchTourViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val cycleTransactions by viewModel.cycleTransactions.collectAsStateWithLifecycle()
    val tourCompleted by tourViewModel.tourCompleted.collectAsStateWithLifecycle()
    val cycleBudget by viewModel.cycleBudgetSummary.collectAsStateWithLifecycle()
    val unassignedSpend by viewModel.unassignedSpendMilliJod.collectAsStateWithLifecycle()
    val selectedCycle by viewModel.selectedCycle.collectAsStateWithLifecycle()
    val cycles by viewModel.cycles.collectAsStateWithLifecycle()
    val projected by viewModel.projectedCycleEndSpend.collectAsStateWithLifecycle()
    val needsReview by viewModel.needsReviewCount.collectAsStateWithLifecycle()
    val previousCycleHasCategories by viewModel.previousCycleHasCategories.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val accountNamesById = remember(accounts) { accounts.associate { it.id to it.name } }
    val categoryNamesById = remember(rows) { rows.associate { it.category.id to it.category.name } }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val cycleDateFormatter = remember {
        DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    }

    fun formatCycleRange(startEpochDay: Long, endEpochDay: Long): String {
        val start = LocalDate.ofEpochDay(startEpochDay).format(cycleDateFormatter)
        val end = LocalDate.ofEpochDay(endEpochDay).format(cycleDateFormatter)
        return "$start – $end"
    }

    var manualOpen by remember { mutableStateOf(false) }
    var manualMerchant by remember { mutableStateOf("") }
    var manualAmount by remember { mutableStateOf("") }
    var manualCategoryId by remember { androidx.compose.runtime.mutableLongStateOf(-1L) }
    var manualAccountId by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var manualParseFailed by remember { mutableStateOf(false) }

    var cyclePickerOpen by remember { mutableStateOf(false) }
    var copyConfirmOpen by remember { mutableStateOf(false) }
    var editingCycle by remember {
        mutableStateOf<com.anasexpenses.budget.data.local.entity.CycleEntity?>(null)
    }

    val context = LocalContext.current
    val appName = stringResource(R.string.app_name)
    val s = LocalSpacing.current

    val copyNoSourceMsg = stringResource(R.string.home_copy_no_source)
    val copyResultAddedFmt = stringResource(R.string.home_copy_result_added)
    val copyResultReplacedFmt = stringResource(R.string.home_copy_result_replaced)
    val runCopyFromLastCycle = {
        viewModel.copyFromLastCycle { result ->
            scope.launch {
                val msg = when {
                    result.copiedCount == 0 -> copyNoSourceMsg
                    result.replacedExistingCount == 0 -> String.format(
                        Locale.getDefault(),
                        copyResultAddedFmt,
                        result.copiedCount,
                    )
                    else -> String.format(
                        Locale.getDefault(),
                        copyResultReplacedFmt,
                        result.copiedCount,
                        result.relinkedTransactionCount,
                    )
                }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val fabExtended by remember {
        derivedStateOf { listState.firstVisibleItemScrollOffset == 0 }
    }
    val dayFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()) }
    val todayLabel = stringResource(R.string.transactions_day_today)
    val yesterdayLabel = stringResource(R.string.transactions_day_yesterday)
    val todayDate = LocalDate.now()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                expanded = fabExtended,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                onClick = {
                    manualMerchant = ""
                    manualAmount = ""
                    manualCategoryId = -1L
                    manualParseFailed = false
                    manualOpen = true
                },
                icon = {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(R.string.home_add_transaction),
                    )
                },
                text = { Text(stringResource(R.string.home_add_transaction)) },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = s.lg),
            verticalArrangement = Arrangement.spacedBy(s.md),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = s.md, bottom = FabClearance),
        ) {
            item("permission_banner") {
                SmsBankPermissionBanner(modifier = Modifier.padding(bottom = s.xs))
            }

            item("header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_title),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        // The cycle range doubles as the cycle switcher.
                        Row(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .clickable { cyclePickerOpen = true },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = selectedCycle?.let {
                                    formatCycleRange(it.startEpochDay, it.endEpochDay)
                                } ?: stringResource(R.string.home_no_cycle),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = stringResource(R.string.home_cycle_picker_title),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            val cycleLabel = selectedCycle?.let {
                                formatCycleRange(it.startEpochDay, it.endEpochDay)
                            } ?: ""
                            val text = HomeShareTextBuilder.build(
                                appName = appName,
                                monthLabel = cycleLabel,
                                rows = rows,
                                unassignedMilliJod = unassignedSpend,
                            )
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                                putExtra(
                                    Intent.EXTRA_SUBJECT,
                                    context.getString(R.string.home_share_subject),
                                )
                            }
                            context.startActivity(
                                Intent.createChooser(
                                    send,
                                    context.getString(R.string.home_share_chooser),
                                ),
                            )
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = stringResource(R.string.home_share_summary),
                        )
                    }
                }
            }

            item("summary") {
                val cycle = selectedCycle
                val todayEpochDay = todayDate.toEpochDay()
                SummaryTile(
                    spentMilliJod = cycleBudget.includedSpentMilliJod,
                    targetMilliJod = cycleBudget.totalTargetMilliJod,
                    projectedMilliJod = projected,
                    dayOfCycle = cycle
                        ?.takeIf { todayEpochDay in it.startEpochDay..it.endEpochDay }
                        ?.let { (todayEpochDay - it.startEpochDay + 1L).toInt() },
                    daysInCycle = cycle?.let { (it.endEpochDay - it.startEpochDay + 1L).toInt() } ?: 0,
                )
            }

            if (needsReview > 0) {
                item("needs_review") {
                    NeedsReviewBanner(count = needsReview, onClick = onNeedsReviewClick)
                }
            }

            item("where_it_goes") {
                WhereItGoesTile(rows = rows, unassignedMilliJod = unassignedSpend)
            }

            item("transactions_section_header") {
                Text(
                    text = stringResource(R.string.home_transactions_section),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = s.sm),
                )
            }

            if (cycleTransactions.isEmpty()) {
                item("transactions_empty") {
                    BudgetCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.home_transactions_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                val grouped = com.anasexpenses.budget.ui.transactions.groupByDay(cycleTransactions)
                grouped.forEach { (day, txns) ->
                    stickyHeader(key = "day-${day.toEpochDay()}") {
                        val text = when (day) {
                            todayDate -> todayLabel
                            todayDate.minusDays(1) -> yesterdayLabel
                            else -> day.format(dayFormatter)
                        }
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(horizontal = s.xs, vertical = s.xs),
                        )
                    }
                    item(key = "day-card-${day.toEpochDay()}") {
                        TransactionDayCard(
                            transactions = txns,
                            onTransactionClick = onTransactionClick,
                            categoryNamesById = categoryNamesById,
                            accountNamesById = accountNamesById,
                        )
                    }
                }
            }
        }
    }

    // A system dialog on top (the notification permission prompt on first launch) takes window
    // focus; hold the tip until it's gone so it isn't shown, and timed out, behind it.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val fabClearancePx = with(LocalDensity.current) { FabClearance.roundToPx() }
    Coachmark(
        visible = !tourCompleted && windowFocused,
        alignment = Alignment.BottomEnd,
        offset = IntOffset(0, -fabClearancePx),
        onDismiss = { tourViewModel.markTourCompleted() },
        body = stringResource(R.string.coachmark_fab_body),
        actionLabel = stringResource(R.string.coachmark_dismiss),
    )

    if (cyclePickerOpen) {
        AlertDialog(
            onDismissRequest = { cyclePickerOpen = false },
            title = { Text(stringResource(R.string.home_cycle_picker_title)) },
            text = {
                Column {
                    if (previousCycleHasCategories) {
                        TextButton(
                            onClick = {
                                cyclePickerOpen = false
                                if (rows.isEmpty()) {
                                    runCopyFromLastCycle()
                                } else {
                                    copyConfirmOpen = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = s.sm),
                        ) {
                            Text(stringResource(R.string.home_copy_last_cycle))
                        }
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(cycles, key = { it.id }) { cycle ->
                            val today = LocalDate.now().toEpochDay()
                            val isActive = today in cycle.startEpochDay..cycle.endEpochDay
                            val activeSuffix = if (isActive) " · ${stringResource(R.string.cycle_active_pill)}" else ""
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = formatCycleRange(cycle.startEpochDay, cycle.endEpochDay) + activeSuffix,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            scope.launch {
                                                viewModel.selectCycle(cycle.id)
                                                cyclePickerOpen = false
                                            }
                                        }
                                        .padding(vertical = s.md),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                IconButton(
                                    onClick = {
                                        cyclePickerOpen = false
                                        editingCycle = cycle
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.cycle_edit_title),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { cyclePickerOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val editing = editingCycle
    if (editing != null) {
        EditCycleDialog(
            initialStart = LocalDate.ofEpochDay(editing.startEpochDay),
            initialEnd = LocalDate.ofEpochDay(editing.endEpochDay),
            initialLabel = editing.label.orEmpty(),
            canDelete = cycles.size > 1,
            onDismiss = { editingCycle = null },
            onSave = { start, end, label ->
                viewModel.updateCycle(editing.id, start, end, label) { ok ->
                    if (ok) editingCycle = null
                    if (!ok) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.cycle_edit_save_failed),
                            )
                        }
                    }
                }
            },
            onDelete = {
                viewModel.deleteCycle(editing.id) { ok ->
                    if (ok) editingCycle = null
                    if (!ok) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.cycle_edit_delete_blocked),
                            )
                        }
                    }
                }
            },
        )
    }

    if (copyConfirmOpen) {
        AlertDialog(
            onDismissRequest = { copyConfirmOpen = false },
            title = { Text(stringResource(R.string.home_copy_replace_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.home_copy_replace_body,
                        selectedCycle?.let {
                            formatCycleRange(it.startEpochDay, it.endEpochDay)
                        } ?: "",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        copyConfirmOpen = false
                        runCopyFromLastCycle()
                    },
                ) { Text(stringResource(R.string.home_copy_replace_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { copyConfirmOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (manualOpen) {
        AlertDialog(
            onDismissRequest = { manualOpen = false },
            title = { Text(stringResource(R.string.manual_entry_add)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(s.md),
                ) {
                    selectedCycle?.let {
                        Text(
                            text = stringResource(
                                R.string.category_edit_cycle_line,
                                formatCycleRange(it.startEpochDay, it.endEpochDay),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedTextField(
                        value = manualMerchant,
                        onValueChange = { manualMerchant = it; manualParseFailed = false },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.manual_entry_merchant_label)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = manualAmount,
                        onValueChange = { manualAmount = it; manualParseFailed = false },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.manual_entry_amount_label)) },
                        supportingText = {
                            Text(
                                if (manualParseFailed)
                                    stringResource(R.string.manual_entry_parse_failed)
                                else stringResource(R.string.manual_entry_amount_help),
                            )
                        },
                        isError = manualParseFailed,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    com.anasexpenses.budget.ui.components.CategoryDropdownField(
                        categories = rows.map { it.category },
                        selectedCategoryId = manualCategoryId,
                        onCategoryIdChange = { manualCategoryId = it },
                        label = stringResource(R.string.transactions_category_pick),
                        includeUnassigned = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (accounts.isNotEmpty()) {
                        com.anasexpenses.budget.ui.components.AccountDropdownField(
                            accounts = accounts,
                            selectedAccountId = if (manualAccountId > 0L) manualAccountId else accounts.first().id,
                            onAccountIdChange = { manualAccountId = it },
                            label = stringResource(R.string.transaction_edit_account_label),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedAccountId = if (manualAccountId > 0L) manualAccountId else accounts.firstOrNull()?.id
                        viewModel.insertManualEntry(
                            merchant = manualMerchant,
                            amountJodText = manualAmount,
                            categoryId = manualCategoryId.takeIf { it > 0L },
                            accountId = pickedAccountId,
                        ) { ok ->
                            if (ok) {
                                manualOpen = false
                                manualMerchant = ""
                                manualAmount = ""
                                manualCategoryId = -1L
                                manualAccountId = 0L
                                manualParseFailed = false
                            } else {
                                manualParseFailed = true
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
private fun EditCycleDialog(
    initialStart: LocalDate,
    initialEnd: LocalDate,
    initialLabel: String,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (LocalDate, LocalDate, String?) -> Unit,
    onDelete: () -> Unit,
) {
    var startText by remember { mutableStateOf(initialStart.toString()) }
    var endText by remember { mutableStateOf(initialEnd.toString()) }
    var labelText by remember { mutableStateOf(initialLabel) }
    var error by remember { mutableStateOf(false) }
    var deleteConfirmOpen by remember { mutableStateOf(false) }
    val s = LocalSpacing.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cycle_edit_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = startText,
                    onValueChange = { startText = it; error = false },
                    label = { Text(stringResource(R.string.cycle_start_new_start_label)) },
                    isError = error,
                    singleLine = true,
                )
                Spacer(modifier = Modifier.height(s.sm))
                OutlinedTextField(
                    value = endText,
                    onValueChange = { endText = it; error = false },
                    label = { Text(stringResource(R.string.cycle_start_new_end_label)) },
                    isError = error,
                    supportingText = if (error) {
                        { Text(stringResource(R.string.cycle_edit_save_invalid)) }
                    } else null,
                    singleLine = true,
                )
                Spacer(modifier = Modifier.height(s.sm))
                if (canDelete) {
                    TextButton(onClick = { deleteConfirmOpen = true }) {
                        Text(stringResource(R.string.cycle_edit_delete))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val start = runCatching { LocalDate.parse(startText.trim()) }.getOrNull()
                    val end = runCatching { LocalDate.parse(endText.trim()) }.getOrNull()
                    if (start == null || end == null || end.isBefore(start)) {
                        error = true
                    } else {
                        onSave(start, end, labelText.trim().ifBlank { null })
                    }
                },
            ) { Text(stringResource(R.string.cycle_edit_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )

    if (deleteConfirmOpen) {
        AlertDialog(
            onDismissRequest = { deleteConfirmOpen = false },
            title = { Text(stringResource(R.string.cycle_edit_delete_confirm_title)) },
            text = { Text(stringResource(R.string.cycle_edit_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmOpen = false
                        onDelete()
                    },
                ) { Text(stringResource(R.string.cycle_edit_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
