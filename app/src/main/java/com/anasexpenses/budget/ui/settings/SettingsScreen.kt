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
    val cycleDay by viewModel.budgetCycleStartDay.collectAsStateWithLifecycle()
    var cycleMenuOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var pasteBody by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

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
        // Budget cycle
        // -----------------------------------------------------------------
        Box(modifier = Modifier.padding(horizontal = s.lg)) {
            SettingsSection(title = stringResource(R.string.settings_budget_cycle_title)) {
                SettingsRow(
                    label = stringResource(R.string.settings_budget_cycle_current, cycleDay),
                    value = cycleDay.toString(),
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.icon_more),
                        )
                    },
                    onClick = { cycleMenuOpen = true },
                )
                Text(
                    stringResource(R.string.settings_budget_cycle_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = s.lg, vertical = s.xs),
                )
            }
            DropdownMenu(
                expanded = cycleMenuOpen,
                onDismissRequest = { cycleMenuOpen = false },
            ) {
                for (day in 1..28) {
                    DropdownMenuItem(
                        text = { Text(day.toString()) },
                        onClick = {
                            viewModel.setBudgetCycleStartDay(day)
                            cycleMenuOpen = false
                        },
                    )
                }
            }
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
