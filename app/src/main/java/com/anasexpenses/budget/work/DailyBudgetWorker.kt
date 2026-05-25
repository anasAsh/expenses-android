package com.anasexpenses.budget.work

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first

/** Daily refresh for predictive alerts and missed thresholds (PRD §9). */
class DailyBudgetWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(
            applicationContext,
            BudgetWorkerEntryPoint::class.java,
        )
        val current = ep.cycleRepository().getCurrent()
        if (current != null) {
            ep.budgetAlertCoordinator().refreshAlerts(current.id)
        }
        val backupTreeUri = ep.userPreferencesRepository().dailyBackupTreeUri.first()
        if (!backupTreeUri.isNullOrBlank()) {
            val backupOk = runCatching {
                ep.databaseExportHelper().checkpointAndCopyToTreeUri(
                    treeUri = Uri.parse(backupTreeUri),
                    fileName = DAILY_BACKUP_FILE_NAME,
                )
            }.isSuccess
            if (!backupOk) {
                return Result.retry()
            }
        }
        return Result.success()
    }

    companion object {
        private const val DAILY_BACKUP_FILE_NAME = "anas-budget-daily-backup.db"
    }
}
