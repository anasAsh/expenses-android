package com.anasexpenses.budget.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.domain.money.formatJodFromMilli
import com.anasexpenses.budget.ui.theme.LocalSpacing
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    modifier: Modifier = Modifier,
    onAddAccount: () -> Unit = {},
    onEditAccount: (Long) -> Unit = {},
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val selectedCycle by viewModel.selectedCycle.collectAsStateWithLifecycle()
    val selectedAccountId by viewModel.selectedAccountId.collectAsStateWithLifecycle()
    val transactions by viewModel.selectedAccountTransactions.collectAsStateWithLifecycle()
    val s = LocalSpacing.current

    LaunchedEffect(selectedCycle?.id) { viewModel.refresh() }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val fabExtended by remember { derivedStateOf { listState.firstVisibleItemScrollOffset == 0 } }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                expanded = fabExtended,
                onClick = onAddAccount,
                icon = { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.account_add_title)) },
                text = { Text(stringResource(R.string.account_add_title)) },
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
            contentPadding = PaddingValues(vertical = s.md),
        ) {
            item("header") {
                Text(
                    text = stringResource(R.string.accounts_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            items(accounts, key = { it.account.id }) { summary ->
                AccountCard(
                    summary = summary,
                    onClick = { viewModel.selectAccount(summary.account.id) },
                    onEditClick = { onEditAccount(summary.account.id) },
                )
            }
        }
    }

    if (selectedAccountId != null) {
        val selectedName = accounts.find { it.account.id == selectedAccountId }?.account?.name.orEmpty()
        ModalBottomSheet(
            onDismissRequest = { viewModel.selectAccount(null) },
            sheetState = sheetState,
        ) {
            AccountTransactionsSheet(
                accountName = selectedName,
                transactions = transactions,
                modifier = Modifier.padding(bottom = s.lg),
            )
        }
    }
}

@Composable
private fun AccountCard(
    summary: AccountSummary,
    onClick: () -> Unit,
    onEditClick: () -> Unit,
) {
    val s = LocalSpacing.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(s.lg),
            verticalArrangement = Arrangement.spacedBy(s.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = summary.account.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onEditClick) {
                    Text(stringResource(R.string.icon_edit))
                }
            }
            Text(
                text = stringResource(R.string.account_spend_line, formatJodFromMilli(summary.spendMilliJod)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val identifierText = summary.identifiers.joinToString(" · ") { "*${it.identifier}" }
            if (identifierText.isNotEmpty()) {
                Text(
                    text = identifierText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AccountTransactionsSheet(
    accountName: String,
    transactions: List<TransactionEntity>,
    modifier: Modifier = Modifier,
) {
    val s = LocalSpacing.current
    Column(modifier = modifier) {
        Text(
            text = accountName,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = s.lg).padding(bottom = s.sm),
        )
        HorizontalDivider()
        if (transactions.isEmpty()) {
            Text(
                text = stringResource(R.string.account_no_transactions),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(s.lg),
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = s.sm)) {
                items(transactions, key = { it.id }) { tx ->
                    TransactionSheetRow(tx = tx)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = s.lg))
                }
            }
        }
    }
}

@Composable
private fun TransactionSheetRow(tx: TransactionEntity) {
    val s = LocalSpacing.current
    val dateStr = remember(tx.dateEpochDay) {
        LocalDate.ofEpochDay(tx.dateEpochDay).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
    val amountText = if (tx.isRefund) {
        "+ ${formatJodFromMilli(tx.amountMilliJod)}"
    } else {
        formatJodFromMilli(tx.amountMilliJod)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = s.lg, vertical = s.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = tx.merchant, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = dateStr,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = amountText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (tx.isRefund) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
