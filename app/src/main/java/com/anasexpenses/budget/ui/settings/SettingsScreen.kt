package com.anasexpenses.budget.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.components.BudgetButton
import com.anasexpenses.budget.ui.components.BudgetCard
import com.anasexpenses.budget.ui.components.BudgetTextButton
import com.anasexpenses.budget.ui.components.SettingsRow
import com.anasexpenses.budget.ui.components.SettingsRowDivider
import com.anasexpenses.budget.ui.components.SettingsSection
import com.anasexpenses.budget.ui.theme.LocalSpacing

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val smsRows by viewModel.smsTransactionRows.collectAsStateWithLifecycle()
    val manualRows by viewModel.manualTransactionRows.collectAsStateWithLifecycle()
    val dailyBackupTreeUri by viewModel.dailyBackupTreeUri.collectAsStateWithLifecycle()
    val activeCycle by viewModel.activeCycle.collectAsStateWithLifecycle()
    val capturedNotifications by viewModel.capturedNotifications.collectAsStateWithLifecycle()
    var startCycleOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var pasteBody by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    val cycleDateFormatter = remember {
        java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.getDefault())
    }

    val createDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportToUri(uri) { ok ->
                status = context.getString(
                    if (ok) R.string.settings_export_done else R.string.settings_export_failed,
                )
            }
        }
    }
    val pickBackupFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setDailyBackupFolder(uri) { ok ->
                status = context.getString(
                    if (ok) R.string.settings_daily_backup_enabled_done else R.string.settings_daily_backup_enable_failed,
                )
            }
        }
    }

    val s = LocalSpacing.current
    // Results of the actions below (import, export, backup…) surface as a snackbar; the page
    // is long, so a status line at the bottom went unseen.
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(status) {
        status?.let {
            snackbarHostState.showSnackbar(it)
            status = null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = s.md),
            verticalArrangement = Arrangement.spacedBy(s.md),
        ) {
            Text(
                stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = s.lg, vertical = s.sm),
            )

            // -----------------------------------------------------------------
            // Active cycle
            // -----------------------------------------------------------------
            Box(modifier = Modifier.padding(horizontal = s.lg)) {
                SettingsSection(title = stringResource(R.string.settings_active_cycle_title)) {
                    val labelText = activeCycle?.let {
                        val start = java.time.LocalDate.ofEpochDay(it.startEpochDay).format(cycleDateFormatter)
                        val end = java.time.LocalDate.ofEpochDay(it.endEpochDay).format(cycleDateFormatter)
                        stringResource(R.string.settings_active_cycle_range, start, end)
                    } ?: stringResource(R.string.settings_active_cycle_none)
                    SettingsRow(label = labelText, leadingIcon = Icons.Outlined.DateRange)
                    SettingsRowDivider()
                    SettingsRow(
                        label = stringResource(R.string.cycle_start_new_title),
                        leadingIcon = Icons.Outlined.Autorenew,
                        onClick = { startCycleOpen = true },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }

            if (startCycleOpen) {
                StartNewCycleDialog(
                    onDismiss = { startCycleOpen = false },
                    onConfirm = { startDate, endDate ->
                        viewModel.startNewCycle(startDate, endDate) { ok ->
                            status = context.getString(
                                if (ok) R.string.cycle_start_new_done else R.string.cycle_start_new_failed,
                            )
                            startCycleOpen = false
                        }
                    },
                )
            }

            // -----------------------------------------------------------------
            // Bank SMS
            // -----------------------------------------------------------------
            Box(modifier = Modifier.padding(horizontal = s.lg)) {
                SettingsSection(title = stringResource(R.string.settings_metrics_title)) {
                    SettingsRow(
                        label = stringResource(R.string.settings_metrics_template,
                            smsRows.toString(), manualRows.toString()),
                        leadingIcon = Icons.Outlined.Insights,
                    )
                    SettingsRowDivider()
                    SettingsRow(
                        label = stringResource(R.string.settings_sms_backfill),
                        leadingIcon = Icons.Outlined.Sms,
                        onClick = {
                            viewModel.runInboxBackfill { n ->
                                status = context.getString(R.string.settings_backfill_done, n)
                            }
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }

            // -----------------------------------------------------------------
            // Backup
            // -----------------------------------------------------------------
            Box(modifier = Modifier.padding(horizontal = s.lg)) {
                SettingsSection(title = stringResource(R.string.settings_daily_backup_title)) {
                    SettingsRow(
                        label = stringResource(
                            if (dailyBackupTreeUri.isNullOrBlank()) {
                                R.string.settings_daily_backup_status_off
                            } else {
                                R.string.settings_daily_backup_status_on
                            },
                        ),
                        leadingIcon = Icons.Outlined.Schedule,
                    )
                    SettingsRowDivider()
                    if (dailyBackupTreeUri.isNullOrBlank()) {
                        SettingsRow(
                            label = stringResource(R.string.settings_daily_backup_enable),
                            leadingIcon = Icons.Outlined.FolderOpen,
                            onClick = { pickBackupFolder.launch(null) },
                            trailing = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    } else {
                        SettingsRow(
                            label = stringResource(R.string.settings_daily_backup_disable),
                            leadingIcon = Icons.Outlined.Block,
                            onClick = {
                                viewModel.disableDailyBackup { ok ->
                                    status = context.getString(
                                        if (ok) R.string.settings_daily_backup_disabled_done
                                        else R.string.settings_daily_backup_disable_failed,
                                    )
                                }
                            },
                        )
                    }
                    SettingsRowDivider()
                    SettingsRow(
                        label = stringResource(R.string.settings_export_db),
                        leadingIcon = Icons.Outlined.SaveAlt,
                        onClick = { createDoc.launch("anas-budget-backup.db") },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }

            // -----------------------------------------------------------------
            // About
            // -----------------------------------------------------------------
            Box(modifier = Modifier.padding(horizontal = s.lg)) {
                SettingsSection(title = stringResource(R.string.settings_about_title)) {
                    SettingsRow(
                        label = stringResource(R.string.settings_privacy_policy),
                        leadingIcon = Icons.Outlined.Policy,
                        onClick = {
                            viewModel.openPrivacyPolicyUrl(
                                context.getString(R.string.privacy_policy_url),
                            )
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }

            // -----------------------------------------------------------------
            // Debug paste-SMS card (kept as-is, less prominent)
            // -----------------------------------------------------------------
            Box(modifier = Modifier.padding(horizontal = s.lg)) {
                BudgetCard {
                    Text(
                        stringResource(R.string.settings_debug_paste_sms),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(s.sm))
                    OutlinedTextField(
                        value = pasteBody,
                        onValueChange = { pasteBody = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        label = { Text(stringResource(R.string.settings_paste_sms_hint)) },
                    )
                    Spacer(modifier = Modifier.height(s.sm))
                    BudgetButton(
                        label = stringResource(R.string.settings_parse_pasted_sms),
                        onClick = {
                            viewModel.ingestPastedSms(pasteBody) { ok ->
                                status = context.getString(
                                    if (ok) R.string.settings_paste_ingested
                                    else R.string.settings_paste_empty,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Box(modifier = Modifier.padding(horizontal = s.lg)) {
                NotificationCaptureCard(
                    captured = capturedNotifications,
                    onRefresh = viewModel::refreshCapturedNotifications,
                    onClear = viewModel::clearCapturedNotifications,
                )
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun StartNewCycleDialog(
    onDismiss: () -> Unit,
    onConfirm: (java.time.LocalDate, java.time.LocalDate) -> Unit,
) {
    val today = java.time.LocalDate.now()
    var startText by remember { mutableStateOf(today.toString()) }
    var endText by remember { mutableStateOf(today.plusDays(29L).toString()) }
    var error by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cycle_start_new_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.cycle_start_new_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                androidx.compose.foundation.layout.Spacer(
                    modifier = Modifier.height(LocalSpacing.current.md),
                )
                OutlinedTextField(
                    value = startText,
                    onValueChange = { startText = it; error = false },
                    label = { Text(stringResource(R.string.cycle_start_new_start_label)) },
                    isError = error,
                    singleLine = true,
                )
                androidx.compose.foundation.layout.Spacer(
                    modifier = Modifier.height(LocalSpacing.current.sm),
                )
                OutlinedTextField(
                    value = endText,
                    onValueChange = { endText = it; error = false },
                    label = { Text(stringResource(R.string.cycle_start_new_end_label)) },
                    isError = error,
                    supportingText = if (error) {
                        { Text(stringResource(R.string.cycle_start_new_dates_invalid)) }
                    } else null,
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = {
                    val start = runCatching { java.time.LocalDate.parse(startText.trim()) }.getOrNull()
                    val end = runCatching { java.time.LocalDate.parse(endText.trim()) }.getOrNull()
                    if (start == null || end == null || end.isBefore(start)) {
                        error = true
                    } else {
                        onConfirm(start, end)
                    }
                },
            ) { Text(stringResource(R.string.cycle_start_new_confirm)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
