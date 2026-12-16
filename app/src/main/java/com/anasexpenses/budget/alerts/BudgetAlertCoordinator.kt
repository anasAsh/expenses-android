package com.anasexpenses.budget.alerts

import com.anasexpenses.budget.data.local.dao.AlertEventDao
import com.anasexpenses.budget.data.local.dao.CategoryDao
import com.anasexpenses.budget.data.local.dao.CycleDao
import com.anasexpenses.budget.data.local.dao.TransactionDao
import com.anasexpenses.budget.data.local.entity.AlertEventEntity
import com.anasexpenses.budget.data.local.entity.AlertThresholdType
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.domain.alerts.PredictiveEvaluator
import com.anasexpenses.budget.domain.alerts.SmallCategoryGate
import com.anasexpenses.budget.domain.money.formatJodFromMilli
import com.anasexpenses.budget.notifications.BudgetNotificationHelper
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BudgetAlertCoordinator @Inject constructor(
    private val categoryDao: CategoryDao,
    private val cycleDao: CycleDao,
    private val transactionDao: TransactionDao,
    private val alertEventDao: AlertEventDao,
    private val notifications: BudgetNotificationHelper,
) {

    suspend fun refreshAlerts(cycleId: Long) {
        val cycle = cycleDao.getById(cycleId) ?: return
        evaluateThresholds(cycle)
        evaluatePredictive(cycle)
    }

    private suspend fun evaluateThresholds(cycle: CycleEntity) {
        val totalBudgetMilli = categoryDao.sumTargetsIncludedForCycle(cycle.id)
        val top = categoryDao.getByCycle(cycle.id)
            .filter { !it.excludedFromSpend }
            .sortedByDescending { it.monthlyTargetMilliJod }
            .take(5)

        val pendingAlerts = mutableListOf<Triple<Int, String, String>>()

        for (c in top) {
            val target = c.monthlyTargetMilliJod
            if (target <= 0L) continue
            if (SmallCategoryGate.shouldSuppressPush(target, totalBudgetMilli)) continue

            val spent = transactionDao.sumSignedMilliJodForCategoryInRange(
                c.id, cycle.startEpochDay, cycle.endEpochDay,
            ) ?: 0L

            val tiers = listOf(
                Triple(AlertThresholdType.T100, 100L, "Budget exceeded"),
                Triple(AlertThresholdType.T85, 85L, "Approaching limit"),
                Triple(AlertThresholdType.T70, 70L, "Usage notice"),
            )
            for ((type, pct, tierTitle) in tiers) {
                if (spent * 100L < target * pct) continue
                if (alertEventDao.countFor(c.id, cycle.id, type) > 0) continue

                alertEventDao.insert(
                    AlertEventEntity(
                        categoryId = c.id,
                        cycleId = cycle.id,
                        thresholdType = type,
                        sentAtEpochMillis = System.currentTimeMillis(),
                    ),
                )
                val body = "${c.name}: spent ${formatJodFromMilli(spent)} / ${formatJodFromMilli(target)} JOD"
                val notifId = stableNotifId(c.id, cycle.id, type)
                pendingAlerts.add(Triple(notifId, tierTitle, body))
            }
        }

        when {
            pendingAlerts.isEmpty() -> Unit
            pendingAlerts.size == 1 -> {
                val (id, title, body) = pendingAlerts.first()
                notifications.showBudgetAlert(id, title, body)
            }
            else -> {
                val pairs = pendingAlerts.map { it.second to it.third }
                notifications.showBudgetAlertDigest("cycle-${cycle.id}", pairs)
            }
        }
    }

    private suspend fun evaluatePredictive(cycle: CycleEntity) {
        val today = LocalDate.now().toEpochDay()
        if (today !in cycle.startEpochDay..cycle.endEpochDay) return
        val totalBudgetMilli = categoryDao.sumTargetsIncludedForCycle(cycle.id)
        val top = categoryDao.getByCycle(cycle.id)
            .filter { !it.excludedFromSpend }
            .sortedByDescending { it.monthlyTargetMilliJod }
            .take(5)

        val dayOfCycle = (today - cycle.startEpochDay + 1L).toInt()
        val daysInCycle = (cycle.endEpochDay - cycle.startEpochDay + 1L).toInt().coerceAtLeast(1)

        for (c in top) {
            val target = c.monthlyTargetMilliJod
            if (target <= 0L) continue
            if (SmallCategoryGate.shouldSuppressPush(target, totalBudgetMilli)) continue

            val spent = transactionDao.sumSignedMilliJodForCategoryInRange(
                c.id, cycle.startEpochDay, cycle.endEpochDay,
            ) ?: 0L
            val projected = PredictiveEvaluator.projectedMonthEndSpend(spent, dayOfCycle, daysInCycle)
            if (!PredictiveEvaluator.exceedsPredictiveThreshold(projected, target)) continue
            if (alertEventDao.countFor(c.id, cycle.id, AlertThresholdType.PREDICTIVE) > 0) continue

            alertEventDao.insert(
                AlertEventEntity(
                    categoryId = c.id,
                    cycleId = cycle.id,
                    thresholdType = AlertThresholdType.PREDICTIVE,
                    sentAtEpochMillis = System.currentTimeMillis(),
                ),
            )
            notifications.showBudgetAlert(
                notificationId = stableNotifId(c.id, cycle.id, AlertThresholdType.PREDICTIVE),
                title = "Spending pace",
                body = "${c.name}: at this pace you may exceed budget this cycle.",
            )
        }
    }

    private fun stableNotifId(categoryId: Long, cycleId: Long, thresholdType: String): Int {
        val raw = categoryId xor cycleId xor thresholdType.hashCode().toLong()
        return (raw and 0x7fff_ffffL).toInt()
    }
}
