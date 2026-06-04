package com.anasexpenses.budget.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.anasexpenses.budget.alerts.BudgetAlertCoordinator
import com.anasexpenses.budget.data.CycleRepository
import com.anasexpenses.budget.data.export.DatabaseExportHelper
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import dagger.hilt.android.EntryPointAccessors
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JVM tests for [DailyBudgetWorker]. The worker pulls collaborators via
 * [EntryPointAccessors.fromApplication], which we mock statically — same pattern as
 * `SmsTransactionReceiverTest`. We verify three branches:
 *   1. Cycle present + no backup URI → coordinator runs, backup skipped, success.
 *   2. Cycle present + backup URI configured → backup helper invoked, success.
 *   3. No current cycle → worker no-ops on coordinator, still succeeds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
class DailyBudgetWorkerTest {

    private lateinit var context: Context
    private lateinit var coordinator: BudgetAlertCoordinator
    private lateinit var cycleRepo: CycleRepository
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var exportHelper: DatabaseExportHelper
    private lateinit var entryPoint: BudgetWorkerEntryPoint

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        coordinator = mockk(relaxed = true)
        cycleRepo = mockk(relaxed = true)
        prefs = mockk(relaxed = true)
        exportHelper = mockk(relaxed = true)

        entryPoint = mockk(relaxed = true)
        every { entryPoint.budgetAlertCoordinator() } returns coordinator
        every { entryPoint.cycleRepository() } returns cycleRepo
        every { entryPoint.userPreferencesRepository() } returns prefs
        every { entryPoint.databaseExportHelper() } returns exportHelper

        mockkStatic(EntryPointAccessors::class)
        every {
            EntryPointAccessors.fromApplication(any<Context>(), BudgetWorkerEntryPoint::class.java)
        } returns entryPoint
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun cycle(id: Long = 42L) = CycleEntity(
        id = id,
        startEpochDay = 20_000L,
        endEpochDay = 20_030L,
        label = null,
        createdAtEpochMillis = 1_700_000_000_000L,
    )

    private fun newWorker(): DailyBudgetWorker =
        TestListenableWorkerBuilder<DailyBudgetWorker>(context).build()

    @Test
    fun doWork_cyclePresentAndNoBackupUri_invokesCoordinatorOnly_andSucceeds() = runTest {
        coEvery { cycleRepo.getCurrent(any()) } returns cycle(id = 42L)
        every { prefs.dailyBackupTreeUri } returns flowOf(null)

        val result = newWorker().doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 1) { coordinator.refreshAlerts(42L) }
        verify(exactly = 0) { exportHelper.checkpointAndCopyToTreeUri(any(), any()) }
    }

    @Test
    fun doWork_cyclePresentAndBackupUriBlank_skipsBackup_andSucceeds() = runTest {
        coEvery { cycleRepo.getCurrent(any()) } returns cycle()
        // Blank string is treated the same as null per `isNullOrBlank` guard.
        every { prefs.dailyBackupTreeUri } returns flowOf("   ")

        val result = newWorker().doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        verify(exactly = 0) { exportHelper.checkpointAndCopyToTreeUri(any(), any()) }
    }

    @Test
    fun doWork_cyclePresentAndBackupUriSet_invokesExportHelper_andSucceeds() = runTest {
        coEvery { cycleRepo.getCurrent(any()) } returns cycle(id = 7L)
        every { prefs.dailyBackupTreeUri } returns flowOf("content://com.android.externalstorage.documents/tree/primary%3ABackups")

        val result = newWorker().doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 1) { coordinator.refreshAlerts(7L) }
        verify(exactly = 1) { exportHelper.checkpointAndCopyToTreeUri(any(), any()) }
    }

    @Test
    fun doWork_noCurrentCycle_skipsCoordinatorButStillSucceeds() = runTest {
        coEvery { cycleRepo.getCurrent(any()) } returns null
        every { prefs.dailyBackupTreeUri } returns flowOf(null)

        val result = newWorker().doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 0) { coordinator.refreshAlerts(any()) }
        verify(exactly = 0) { exportHelper.checkpointAndCopyToTreeUri(any(), any()) }
    }

    @Test
    fun doWork_backupHelperThrows_returnsRetry() = runTest {
        coEvery { cycleRepo.getCurrent(any()) } returns cycle()
        every { prefs.dailyBackupTreeUri } returns flowOf("content://tree/x")
        every { exportHelper.checkpointAndCopyToTreeUri(any(), any()) } throws RuntimeException("io failed")

        val result = newWorker().doWork()

        assertEquals(ListenableWorker.Result.retry(), result)
    }
}
