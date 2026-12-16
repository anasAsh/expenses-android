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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    Column(
        modifier = modifier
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
                SettingsRow(label = labelText)
                SettingsRowDivider()
                SettingsRow(
                    label = stringResource(R.string.cycle_start_new_title),
                    onClick = { startCycleOpen = true },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.icon_more),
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
                )
                SettingsRowDivider()
                SettingsRow(
                    label = stringResource(R.string.settings_sms_backfill),
                    onClick = {
                        viewModel.runInboxBackfill { n ->
                            status = context.getString(R.string.settings_backfill_done, n)
                        }
                    },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.icon_more),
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
                )
                SettingsRowDivider()
                if (dailyBackupTreeUri.isNullOrBlank()) {
                    SettingsRow(
                        label = stringResource(R.string.settings_daily_backup_enable),
                        onClick = { pickBackupFolder.launch(null) },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.icon_more),
                            )
                        },
                    )
                } else {
                    SettingsRow(
                        label = stringResource(R.string.settings_daily_backup_disable),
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
                    onClick = { createDoc.launch("anas-budget-backup.db") },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.icon_more),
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
                    onClick = {
                        viewModel.openPrivacyPolicyUrl(
                            context.getString(R.string.privacy_policy_url),
                        )
                    },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.icon_more),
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

        status?.let {
            Spacer(Modifier.height(s.xs))
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = s.lg),
            )
        }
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
