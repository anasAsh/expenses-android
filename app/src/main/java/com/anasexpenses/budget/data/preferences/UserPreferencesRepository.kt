package com.anasexpenses.budget.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.anasexpenses.budget.domain.time.BudgetCycle
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore by preferencesDataStore(name = "user_prefs")

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val store get() = context.userPreferencesDataStore

    private object Keys {
        val onboardingComplete = booleanPreferencesKey("onboarding_complete")
        val smsPermissionSkipped = booleanPreferencesKey("sms_permission_skipped")
        val selectedCycleId = longPreferencesKey("selected_cycle_id")

        // Legacy: read-only after the v1→v2 migration so it can compute cycle ranges. Never written.
        val budgetCycleStartDay = intPreferencesKey("budget_cycle_start_day")

        val dailyBackupTreeUri = stringPreferencesKey("daily_backup_tree_uri")
        val firstLaunchTourCompleted = booleanPreferencesKey("first_launch_tour_completed")

        val defaultCashAccountId = longPreferencesKey("default_cash_account_id")
    }

    /**
     * The legacy "budget month start day" preference. Used **only** by [Migration1to2] to map the
     * old `categories.month` column to a cycle's epoch-day range. Runtime code must use cycles.
     */
    val legacyCycleStartDay: Flow<Int> = store.data
        .map { prefs ->
            BudgetCycle.clampStartDay(prefs[Keys.budgetCycleStartDay] ?: BudgetCycle.MIN_START_DAY)
        }
        .distinctUntilChanged()

    /** The cycle the UI is currently focused on, or null when none has been picked yet. */
    val selectedCycleId: Flow<Long?> = store.data
        .map { prefs -> prefs[Keys.selectedCycleId] }
        .distinctUntilChanged()

    suspend fun setSelectedCycleId(id: Long?) {
        store.edit { prefs ->
            if (id == null) prefs.remove(Keys.selectedCycleId) else prefs[Keys.selectedCycleId] = id
        }
    }

    val onboardingComplete: Flow<Boolean> = store.data.map { it[Keys.onboardingComplete] ?: false }

    val smsPermissionSkipped: Flow<Boolean> = store.data.map { it[Keys.smsPermissionSkipped] ?: false }

    val dailyBackupTreeUri: Flow<String?> = store.data.map { it[Keys.dailyBackupTreeUri] }

    /** One-time post-onboarding UI tour; false until completed or skipped. */
    val firstLaunchTourCompleted: Flow<Boolean> = store.data.map { it[Keys.firstLaunchTourCompleted] ?: false }

    suspend fun setOnboardingComplete(value: Boolean) {
        store.edit { it[Keys.onboardingComplete] = value }
    }

    suspend fun setSmsPermissionSkipped(value: Boolean) {
        store.edit { it[Keys.smsPermissionSkipped] = value }
    }

    suspend fun setDailyBackupTreeUri(uri: String?) {
        store.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.dailyBackupTreeUri)
            } else {
                prefs[Keys.dailyBackupTreeUri] = uri
            }
        }
    }

    suspend fun setFirstLaunchTourCompleted(value: Boolean) {
        store.edit { it[Keys.firstLaunchTourCompleted] = value }
    }

    /**
     * Account used as the destination for ATM-withdrawal SMS and the default for manual
     * entries. Null until the user (or app first-launch wiring) sets it; the data layer falls
     * back to "first account by id" when unset.
     */
    val defaultCashAccountId: Flow<Long?> = store.data
        .map { it[Keys.defaultCashAccountId] }
        .distinctUntilChanged()

    suspend fun setDefaultCashAccountId(id: Long?) {
        store.edit { prefs ->
            if (id == null) prefs.remove(Keys.defaultCashAccountId) else prefs[Keys.defaultCashAccountId] = id
        }
    }
}
