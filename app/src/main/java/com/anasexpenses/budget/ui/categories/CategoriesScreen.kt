package com.anasexpenses.budget.ui.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.components.CategoryProgressCard
import com.anasexpenses.budget.ui.home.CategorySpendRow
import com.anasexpenses.budget.ui.theme.LocalSpacing
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun CategoriesScreen(
    modifier: Modifier = Modifier,
    onCycleClick: () -> Unit = {},
    onCategoryClick: (Long) -> Unit = {},
    onEditCategory: (Long) -> Unit = {},
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val selectedCycle by viewModel.selectedCycle.collectAsStateWithLifecycle()
    val previousCycleHasCategories by viewModel.previousCycleHasCategories.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val s = LocalSpacing.current

    val cycleDateFormatter = remember {
        DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    }
    fun formatCycleRange(start: Long, end: Long): String {
        val s1 = LocalDate.ofEpochDay(start).format(cycleDateFormatter)
        val s2 = LocalDate.ofEpochDay(end).format(cycleDateFormatter)
        return "$s1 – $s2"
    }

    var addOpen by remember { mutableStateOf(false) }
    var categoryName by remember { mutableStateOf("") }
    var targetText by remember { mutableStateOf("") }
    var excluded by remember { mutableStateOf(false) }
    var targetError by remember { mutableStateOf(false) }
    var duplicateNameError by remember { mutableStateOf(false) }
    var copyConfirmOpen by remember { mutableStateOf(false) }
    var deleteCategoryRow by remember { mutableStateOf<CategorySpendRow?>(null) }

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
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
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
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = s.md, bottom = 88.dp),
        ) {
            item("header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.categories_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    val cycleLabel = selectedCycle?.let {
                        formatCycleRange(it.startEpochDay, it.endEpochDay)
                    } ?: stringResource(R.string.home_no_cycle)
                    TextButton(onClick = onCycleClick) {
                        Text(cycleLabel)
                    }
                }
            }

            if (rows.isEmpty()) {
                item("empty_state") {
                    EmptyCategoriesCard(
                        canCopy = previousCycleHasCategories,
                        onCopyClick = {
                            if (rows.isEmpty()) runCopyFromLastCycle() else copyConfirmOpen = true
                        },
                        onAddClick = {
                            targetError = false
                            addOpen = true
                        },
                    )
                }
            } else {
                items(rows, key = { "m-${it.category.id}" }) { row ->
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
                        viewModel.deleteCategory(id) {}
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
                        onValueChange = { categoryName = it; duplicateNameError = false },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.category_name_label)) },
                        supportingText = if (duplicateNameError) {
                            { Text(stringResource(R.string.category_duplicate_name)) }
                        } else null,
                        isError = duplicateNameError,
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
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addCategory(
                            categoryName,
                            targetText,
                            excluded,
                            onDuplicateName = { duplicateNameError = true },
                        ) { ok ->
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
