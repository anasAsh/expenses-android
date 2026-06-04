package com.anasexpenses.budget.alerts

import com.anasexpenses.budget.data.BaseRepoTest
import com.anasexpenses.budget.data.Builders
import com.anasexpenses.budget.data.local.entity.AlertThresholdType
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.notifications.BudgetNotificationHelper
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests [BudgetAlertCoordinator] against an in-memory Room DB (via [BaseRepoTest]) with a relaxed
 * mock [BudgetNotificationHelper]. We seed cycle + categories + transactions through the real
 * DAOs, call [BudgetAlertCoordinator.refreshAlerts], then assert on:
 *   - which notification methods fired (single vs digest),
 *   - whether [com.anasexpenses.budget.data.local.dao.AlertEventDao] persisted the threshold,
 *   - idempotency on a second call.
 *
 * The cycle range covers "today" so [BudgetAlertCoordinator.evaluatePredictive] is reachable;
 * predictive-only tests verify it skips when conditions aren't met.
 */
class BudgetAlertCoordinatorTest : BaseRepoTest() {

    private lateinit var notifications: BudgetNotificationHelper
    private lateinit var coordinator: BudgetAlertCoordinator

    /**
     * Cycle window for the threshold-tier tests: positions "today" as the **last day** of a
     * 30-day cycle so the linear projection `spent * daysInCycle / dayOfCycle == spent`. That
     * isolates the threshold-tier branches from the predictive branch — otherwise 70% spend
     * mid-cycle projects to 140% and the predictive notification fires too, polluting counts.
     * Predictive-specific tests build their own cycle window.
     */
    private val today: LocalDate get() = LocalDate.now()
    private val cycleStartDay: Long get() = today.toEpochDay() - 29L
    private val cycleEndDay: Long get() = today.toEpochDay()
    private val txDay: Long get() = today.toEpochDay()

    @Before
    fun setUpCoordinator() {
        notifications = mockk(relaxed = true)
        coordinator = BudgetAlertCoordinator(
            categoryDao = db.categoryDao(),
            cycleDao = db.cycleDao(),
            transactionDao = db.transactionDao(),
            alertEventDao = db.alertEventDao(),
            notifications = notifications,
        )
    }

    private suspend fun seedCycleAndCategory(
        target: Long = 100_000L,
        excluded: Boolean = false,
    ): Pair<Long, Long> {
        val cycleId = db.cycleDao().insert(
            Builders.cycle(startEpochDay = cycleStartDay, endEpochDay = cycleEndDay),
        )
        val categoryId = db.categoryDao().insert(
            Builders.category(
                cycleId = cycleId,
                name = "Groceries",
                monthlyTargetMilliJod = target,
                excludedFromSpend = excluded,
            ),
        )
        return cycleId to categoryId
    }

    @Test
    fun refreshAlerts_unknownCycleId_doesNothing() = runTest {
        coordinator.refreshAlerts(cycleId = 9_999L)

        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
    }

    @Test
    fun refreshAlerts_spendUnderSeventyPercent_doesNotNotify() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 50_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)

        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
        assertEquals(0, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
    }

    @Test
    fun refreshAlerts_spendAtSeventyPercent_firesT70Once_andRecordsEvent() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 70_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)

        // Exactly one alert path fired (single-shot, since only one tier qualified).
        verify(exactly = 1) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
        assertEquals(1, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
        assertEquals(0, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T85))
    }

    @Test
    fun refreshAlerts_calledTwiceForSameThreshold_isIdempotent() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 70_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)
        coordinator.refreshAlerts(cycleId)

        // The second invocation must NOT re-notify or insert a duplicate alert_event row.
        verify(exactly = 1) { notifications.showBudgetAlert(any(), any(), any()) }
        assertEquals(1, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
    }

    @Test
    fun refreshAlerts_spendAtEightyFivePercent_firesBothT85AndT70_viaDigest() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 85_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)

        // Two tiers (T85 + T70) qualified at once → coordinator uses digest, not single.
        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 1) { notifications.showBudgetAlertDigest(any(), any()) }
        assertEquals(1, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T85))
        assertEquals(1, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
    }

    @Test
    fun refreshAlerts_spendOverHundredPercent_firesAllThreeTiers() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 120_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)

        // All three threshold rows present.
        assertEquals(1, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T100))
        assertEquals(1, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T85))
        assertEquals(1, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
        // Multiple lines → digest.
        verify(exactly = 1) { notifications.showBudgetAlertDigest(any(), any()) }
    }

    @Test
    fun refreshAlerts_excludedCategory_isSkipped() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L, excluded = true)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 120_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)

        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
        assertEquals(0, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
    }

    @Test
    fun refreshAlerts_targetBelowSmallCategoryFloor_isSuppressed() = runTest {
        // 29 JOD target → SmallCategoryGate suppresses push regardless of spend %.
        val (cycleId, categoryId) = seedCycleAndCategory(target = 29_000L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 29_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)

        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
        assertEquals(0, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
    }

    @Test
    fun refreshAlerts_dismissedTransactionsDoNotCountTowardSpend() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L)
        // 70k that would trip T70, but it's dismissed → effective spend is 0.
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 70_000L,
                categoryId = categoryId,
                dateEpochDay = txDay,
                status = TxStatus.DISMISSED,
            ),
        )

        coordinator.refreshAlerts(cycleId)

        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
        assertEquals(0, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
    }

    @Test
    fun refreshAlerts_refundReducesSpend_belowThreshold() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 100_000L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 80_000L, categoryId = categoryId, dateEpochDay = txDay),
        )
        // Refund of 30k → net 50k → under 70%.
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 30_000L,
                categoryId = categoryId,
                dateEpochDay = txDay,
                isRefund = true,
                merchant = "Refund Co",
            ),
        )

        coordinator.refreshAlerts(cycleId)

        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
        assertEquals(0, db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70))
    }

    @Test
    fun refreshAlerts_predictiveTrigger_firesPredictiveAlert() = runTest {
        // Set the cycle so that "today" is day 2 of a 30-day cycle. With 30k spent on day 2 of
        // 30, projection = 30k * 30 / 2 = 450k → ≥ 110% of 100k target → predictive fires.
        val cycleId = db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = today.toEpochDay() - 1L,
                endEpochDay = today.toEpochDay() + 28L,
            ),
        )
        val categoryId = db.categoryDao().insert(
            Builders.category(
                cycleId = cycleId,
                name = "Groceries",
                monthlyTargetMilliJod = 100_000L,
            ),
        )
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 30_000L,
                categoryId = categoryId,
                dateEpochDay = today.toEpochDay(),
            ),
        )

        coordinator.refreshAlerts(cycleId)

        assertEquals(
            "predictive row should be recorded",
            1,
            db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.PREDICTIVE),
        )
        // At least one notify call (T70/T85 may also fire because 30k < 70% of 100k so only the
        // predictive path notifies → single, not digest, in this scenario).
        coVerify(atLeast = 1) { notifications.showBudgetAlert(any(), any(), any()) }
    }

    @Test
    fun refreshAlerts_predictiveIdempotent_doesNotInsertDuplicate() = runTest {
        val cycleId = db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = today.toEpochDay() - 1L,
                endEpochDay = today.toEpochDay() + 28L,
            ),
        )
        val categoryId = db.categoryDao().insert(
            Builders.category(cycleId = cycleId, monthlyTargetMilliJod = 100_000L),
        )
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 30_000L,
                categoryId = categoryId,
                dateEpochDay = today.toEpochDay(),
            ),
        )

        coordinator.refreshAlerts(cycleId)
        coordinator.refreshAlerts(cycleId)

        assertEquals(
            1,
            db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.PREDICTIVE),
        )
    }

    @Test
    fun refreshAlerts_zeroTargetCategory_isSkipped() = runTest {
        val (cycleId, categoryId) = seedCycleAndCategory(target = 0L)
        db.transactionDao().insert(
            Builders.transaction(amountMilliJod = 50_000L, categoryId = categoryId, dateEpochDay = txDay),
        )

        coordinator.refreshAlerts(cycleId)

        verify(exactly = 0) { notifications.showBudgetAlert(any(), any(), any()) }
        verify(exactly = 0) { notifications.showBudgetAlertDigest(any(), any()) }
        assertTrue(
            "no events for zero-target category",
            db.alertEventDao().countFor(categoryId, cycleId, AlertThresholdType.T70) == 0,
        )
    }
}
