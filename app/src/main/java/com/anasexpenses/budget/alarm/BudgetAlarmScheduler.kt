package com.anasexpenses.budget.alarm

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Previously scheduled the 00:05 monthly rollover alarm. Auto-rollover has been removed —
 * users opt in via the "Copy from last month" affordance on Home — so this is now a no-op.
 * Kept as a Hilt-injected singleton because [com.anasexpenses.budget.BudgetApplication] and
 * [BootCompletedReceiver] still reference it.
 */
@Singleton
class BudgetAlarmScheduler @Inject constructor(
    @ApplicationContext @Suppress("unused") private val context: Context,
) {
    fun scheduleAll() {
        // No-op. Rollover alarms have been removed.
    }
}
