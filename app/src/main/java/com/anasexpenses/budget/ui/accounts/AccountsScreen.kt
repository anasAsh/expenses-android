package com.anasexpenses.budget.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.anasexpenses.budget.domain.money.formatJodFromMilli
import com.anasexpenses.budget.ui.theme.LocalSpacing

@Composable
fun AccountsScreen(
    modifier: Modifier = Modifier,
    onAccountClick: (Long) -> Unit = {},
    onAddAccount: () -> Unit = {},
    onEditAccount: (Long) -> Unit = {},
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val selectedCycle by viewModel.selectedCycle.collectAsStateWithLifecycle()
    val s = LocalSpacing.current

    // Re-run cycle-scoped sums whenever the visible cycle changes.
    LaunchedEffect(selectedCycle?.id) { viewModel.refresh() }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val fabExtended by remember {
        derivedStateOf { listState.firstVisibleItemScrollOffset == 0 }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                expanded = fabExtended,
                onClick = onAddAccount,
                icon = {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(R.string.account_add_title),
                    )
                },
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
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = s.md),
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
                    onClick = { onAccountClick(summary.account.id) },
                    onLongClick = { onEditAccount(summary.account.id) },
                )
            }
        }
    }
}

@Composable
private fun AccountCard(
    summary: AccountSummary,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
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
                androidx.compose.material3.TextButton(onClick = onLongClick) {
                    Text(stringResource(R.string.icon_edit))
                }
            }
            Text(
                text = stringResource(
                    R.string.account_spend_line,
                    formatJodFromMilli(summary.spendMilliJod),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (summary.account.openingBalanceMilliJod > 0L || summary.incomingTransfersMilliJod > 0L) {
                Text(
                    text = stringResource(
                        R.string.account_balance_line,
                        formatJodFromMilli(summary.runningBalanceMilliJod),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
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
