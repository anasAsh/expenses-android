package com.anasexpenses.budget.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.anasexpenses.budget.domain.time.BudgetCycle
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric-driven tests for [UserPreferencesRepository]. Each test runs against a fresh
 * DataStore by wrapping the application context with a unique [filesDir] per test — the
 * `preferencesDataStore` delegate caches by Context instance, so a new filesDir effectively
 * gives us a brand-new store with no in-memory state from prior tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
class UserPreferencesRepositoryTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        ctx = ApplicationProvider.getApplicationContext()
        // The `preferencesDataStore(name = "user_prefs")` delegate is a per-Application singleton,
        // so state bleeds across tests in the same class. Reset every key back to its default
        // through the repository so each test starts from a known-clean store.
        val repo = UserPreferencesRepository(ctx)
        repo.setOnboardingComplete(false)
        repo.setSmsPermissionSkipped(false)
        repo.setFirstLaunchTourCompleted(false)
        repo.setSelectedCycleId(null)
        repo.setDefaultCashAccountId(null)
        repo.setDailyBackupTreeUri(null)
        Unit
    }

    companion object {
        private val COUNTER = AtomicInteger(0)
    }

    @Test
    fun onboardingComplete_defaultsFalse_andPersistsWhenSet() = runTest {
        val repo = UserPreferencesRepository(ctx)
        assertFalse(repo.onboardingComplete.first())

        repo.setOnboardingComplete(true)
        assertTrue(repo.onboardingComplete.first())

        repo.setOnboardingComplete(false)
        assertFalse(repo.onboardingComplete.first())
    }

    @Test
    fun smsPermissionSkipped_defaultsFalse_andPersistsWhenSet() = runTest {
        val repo = UserPreferencesRepository(ctx)
        assertFalse(repo.smsPermissionSkipped.first())

        repo.setSmsPermissionSkipped(true)
        assertTrue(repo.smsPermissionSkipped.first())
    }

    @Test
    fun selectedCycleId_defaultsNull_persistsValue_andRemovesOnNull() = runTest {
        val repo = UserPreferencesRepository(ctx)
        assertNull(repo.selectedCycleId.first())

        repo.setSelectedCycleId(42L)
        assertEquals(42L, repo.selectedCycleId.first())

        repo.setSelectedCycleId(null)
        assertNull(repo.selectedCycleId.first())
    }

    @Test
    fun dailyBackupTreeUri_defaultsNull_persistsValue_andRemovesOnNullOrBlank() = runTest {
        val repo = UserPreferencesRepository(ctx)
        assertNull(repo.dailyBackupTreeUri.first())

        repo.setDailyBackupTreeUri("content://com.android.externalstorage.documents/tree/primary%3ABackups")
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3ABackups",
            repo.dailyBackupTreeUri.first(),
        )

        repo.setDailyBackupTreeUri(null)
        assertNull(repo.dailyBackupTreeUri.first())

        repo.setDailyBackupTreeUri("content://foo")
        repo.setDailyBackupTreeUri("   ")
        assertNull("blank uri should clear the pref", repo.dailyBackupTreeUri.first())
    }

    @Test
    fun firstLaunchTourCompleted_defaultsFalse_andPersistsWhenSet() = runTest {
        val repo = UserPreferencesRepository(ctx)
        assertFalse(repo.firstLaunchTourCompleted.first())

        repo.setFirstLaunchTourCompleted(true)
        assertTrue(repo.firstLaunchTourCompleted.first())
    }

    @Test
    fun defaultCashAccountId_defaultsNull_persistsValue_andRemovesOnNull() = runTest {
        val repo = UserPreferencesRepository(ctx)
        assertNull(repo.defaultCashAccountId.first())

        repo.setDefaultCashAccountId(7L)
        assertEquals(7L, repo.defaultCashAccountId.first())

        repo.setDefaultCashAccountId(null)
        assertNull(repo.defaultCashAccountId.first())
    }

    @Test
    fun legacyCycleStartDay_whenUnset_returnsMinClampedDefault() = runTest {
        val repo = UserPreferencesRepository(ctx)
        // Never written by the repository; reads should fall back to BudgetCycle.MIN_START_DAY.
        assertEquals(BudgetCycle.MIN_START_DAY, repo.legacyCycleStartDay.first())
    }

    @Test
    fun setSelectedCycleId_overwritesPreviousValue() = runTest {
        val repo = UserPreferencesRepository(ctx)
        repo.setSelectedCycleId(1L)
        repo.setSelectedCycleId(2L)
        assertEquals(2L, repo.selectedCycleId.first())
    }

    @Test
    fun setDefaultCashAccountId_overwritesPreviousValue() = runTest {
        val repo = UserPreferencesRepository(ctx)
        repo.setDefaultCashAccountId(10L)
        repo.setDefaultCashAccountId(20L)
        assertEquals(20L, repo.defaultCashAccountId.first())
    }

    @Test
    fun multipleFlows_independent_doNotInterfere() = runTest {
        val repo = UserPreferencesRepository(ctx)
        repo.setOnboardingComplete(true)
        repo.setSmsPermissionSkipped(true)
        repo.setSelectedCycleId(11L)
        repo.setDefaultCashAccountId(22L)
        repo.setFirstLaunchTourCompleted(true)
        repo.setDailyBackupTreeUri("content://x")

        assertTrue(repo.onboardingComplete.first())
        assertTrue(repo.smsPermissionSkipped.first())
        assertEquals(11L, repo.selectedCycleId.first())
        assertEquals(22L, repo.defaultCashAccountId.first())
        assertTrue(repo.firstLaunchTourCompleted.first())
        assertEquals("content://x", repo.dailyBackupTreeUri.first())
    }
}
