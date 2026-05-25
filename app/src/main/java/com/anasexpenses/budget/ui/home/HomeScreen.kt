package com.anasexpenses.budget.ui.home

import android.content.Intent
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anasexpenses.budget.R
import com.anasexpenses.budget.domain.money.formatJodFromMilli
import com.anasexpenses.budget.ui.components.CategoryProgressCard
import com.anasexpenses.budget.ui.components.Coachmark
import com.anasexpenses.budget.ui.permissions.SmsBankPermissionBanner
import com.anasexpenses.budget.ui.theme.LocalSpacing
import com.anasexpenses.budget.ui.tour.FirstLaunchTourViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onCategoryClick: (Long) -> Unit = {},
    onEditCategory: (Long) -> Unit = {},
    onNeedsReviewClick: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    tourViewModel: FirstLaunchTourViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val tourCompleted by tourViewModel.tourCompleted.collectAsStateWithLifecycle()
    val cycleBudget by viewModel.cycleBudgetSummary.collectAsStateWithLifecycle()
    val unassignedSpend by viewModel.unassignedSpendMilliJod.collectAsStateWithLifecycle()
    val selectedCycle by viewModel.selectedCycle.collectAsStateWithLifecycle()
    val cycles by viewModel.cycles.collectAsStateWithLifecycle()
    val dailyBurnDown by viewModel.dailyBurnDown.collectAsStateWithLifecycle()
    val projected by viewModel.projectedCycleEndSpend.collectAsStateWithLifecycle()
    val needsReview by viewModel.needsReviewCount.collectAsStateWithLifecycle()
    val previousCycleHasCategories by viewModel.previousCycleHasCategories.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val cycleDateFormatter = remember {
        DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    }

    fun formatCycleRange(startEpochDay: Long, endEpochDay: Long): String {
        val start = LocalDate.ofEpochDay(startEpochDay).format(cycleDateFormatter)
        val end = LocalDate.ofEpochDay(endEpochDay).format(cycleDateFormatter)
        return "$start → $end"
    }

    var addOpen by remember { mutableStateOf(false) }
    var categoryName by remember { mutableStateOf("") }
    var targetText by remember { mutableStateOf("") }
    var excluded by remember { mutableStateOf(false) }
    var targetError by remember { mutableStateOf(false) }

    var cyclePickerOpen by remember { mutableStateOf(false) }
    var copyConfirmOpen by remember { mutableStateOf(false) }
    var editingCycle by remember {
        mutableStateOf<com.anasexpenses.budget.data.local.entity.CycleEntity?>(null)
    }
    var deleteCategoryRow by remember { mutableStateOf<CategorySpendRow?>(null) }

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                expanded = fabExtended,
                onClick = {
                    targetError = false
                    addOpen = true
                },
                icon = {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(R.string.home_add_category),
                    )
                },
                text = { Text(stringResource(R.string.home_add_category)) },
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
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = s.md),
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
                    Text(
                        text = stringResource(R.string.home_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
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
                    TextButton(onClick = { cyclePickerOpen = true }) {
                        Text(
                            selectedCycle?.let {
                                formatCycleRange(it.startEpochDay, it.endEpochDay)
                            } ?: stringResource(R.string.home_no_cycle),
                        )
                    }
                }
            }

            item("summary") {
                SummaryTile(
                    spentMilliJod = cycleBudget.includedSpentMilliJod,
                    targetMilliJod = cycleBudget.totalTargetMilliJod,
                    dailySpend = dailyBurnDown,
                    projectedMilliJod = projected,
                )
            }

            item("bento_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(s.md),
                ) {
                    WhereItGoesTile(
                        rows = rows,
                        modifier = Modifier.weight(1f),
                    )
                    NeedsReviewTile(
                        count = needsReview,
                        onClick = onNeedsReviewClick,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (unassignedSpend > 0L) {
                item("unassigned_line") {
                    Text(
                        text = stringResource(
                            R.string.home_unassigned_line,
                            formatJodFromMilli(unassignedSpend),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (rows.isEmpty()) {
                item("empty_state") {
                    EmptyCategoriesCard(
                        canCopy = previousCycleHasCategories,
                        onCopyClick = runCopyFromLastCycle,
                        onAddClick = {
                            targetError = false
                            addOpen = true
                        },
                    )
                }
            } else {
                item("at_risk_header") {
                    Text(
                        text = stringResource(R.string.home_at_risk_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                items(rows, key = { it.category.id }) { row ->
                    CategoryProgressCard(
                        category = row.category,
                        spentMilliJod = row.spentMilliJod,
                        onClick = { onCategoryClick(row.category.id) },
                        onEditClick = { onEditCategory(row.category.id) },
                        onDeleteClick = { deleteCategoryRow = row },
                    )
                }
            }
        }
    }

    Coachmark(
        visible = !tourCompleted,
        onDismiss = { tourViewModel.markTourCompleted() },
        body = stringResource(R.string.coachmark_fab_body),
        actionLabel = stringResource(R.string.coachmark_dismiss),
    )

    val pendingDelete = deleteCategoryRow
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteCategoryRow = null },
            title = { Text(stringResource(R.string.home_delete_category_title)) },
            text = {
                Text(
                    stringResource(R.string.home_delete_category_body, pendingDelete.category.name),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = pendingDelete.category.id
                        deleteCategoryRow = null
                        scope.launch {
                            viewModel.deleteCategory(id) {}
                        }
                    },
                ) { Text(stringResource(R.string.home_delete_category_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCategoryRow = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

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

    if (addOpen) {
        AlertDialog(
            onDismissRequest = { addOpen = false },
            title = { Text(stringResource(R.string.home_add_category_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(s.md),
                ) {
                    OutlinedTextField(
                        value = categoryName,
                        onValueChange = { categoryName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.category_name_label)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { targetText = it; targetError = false },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.category_target_jod_label)) },
                        supportingText = if (targetError) {
                            { Text(stringResource(R.string.category_target_invalid)) }
                        } else null,
                        isError = targetError,
                        singleLine = true,
                    )
                    CategoryRowSwitch(
                        label = stringResource(R.string.category_excluded_label),
                        checked = excluded,
                        onCheckedChange = { excluded = it },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addCategory(categoryName, targetText, excluded) { ok ->
                            if (ok) {
                                addOpen = false
                                categoryName = ""
                                targetText = ""
                                excluded = false
                                targetError = false
                            } else {
                                targetError = true
                            }
                        }
                    },
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        addOpen = false
                        categoryName = ""
                        targetText = ""
                        excluded = false
                        targetError = false
                    },
                ) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun CategoryRowSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun EmptyCategoriesCard(
    canCopy: Boolean,
    onCopyClick: () -> Unit,
    onAddClick: () -> Unit,
) {
    val s = LocalSpacing.current
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(s.lg),
            verticalArrangement = Arrangement.spacedBy(s.sm),
        ) {
            Text(
                text = stringResource(R.string.home_copy_empty_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.home_copy_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(s.sm),
            ) {
                androidx.compose.material3.FilledTonalButton(
                    onClick = onCopyClick,
                    enabled = canCopy,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.home_copy_last_cycle)) }
                TextButton(
                    onClick = onAddClick,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.home_add_category)) }
            }
        }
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
