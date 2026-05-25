package com.anasexpenses.budget.data

import androidx.room.withTransaction
import com.anasexpenses.budget.data.local.BudgetDatabase
import com.anasexpenses.budget.data.local.dao.CycleDao
import com.anasexpenses.budget.data.local.entity.CycleEntity
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class CycleRepository @Inject constructor(
    private val db: BudgetDatabase,
    private val cycleDao: CycleDao,
) {

    fun observeAll(): Flow<List<CycleEntity>> = cycleDao.observeAll()

    fun observeCurrent(today: LocalDate = LocalDate.now()): Flow<CycleEntity?> =
        cycleDao.observeCurrent(today.toEpochDay())

    suspend fun getById(id: Long): CycleEntity? = cycleDao.getById(id)

    suspend fun getCurrent(today: LocalDate = LocalDate.now()): CycleEntity? =
        cycleDao.getCurrent(today.toEpochDay())

    suspend fun getByEpochDay(epochDay: Long): CycleEntity? = cycleDao.getByEpochDay(epochDay)

    suspend fun getPrevious(cycleId: Long): CycleEntity? {
        val target = cycleDao.getById(cycleId) ?: return null
        return cycleDao.getPrevious(target.startEpochDay)
    }

    suspend fun count(): Int = cycleDao.count()

    /**
     * Starts a new cycle running [start]..[end] (inclusive). Defaults to a cycle starting today.
     *
     * Auto-closes any cycle that contains [start] (its `endEpochDay` is rewritten to `start − 1`).
     * If another cycle exists strictly inside `[start, end]`, the operation is rejected (the
     * caller is expected to use [updateCycle] / [deleteCycle] to clean those up first).
     *
     * Returns the id of the new cycle.
     */
    suspend fun startNewCycle(
        start: LocalDate = LocalDate.now(),
        end: LocalDate,
        label: String? = null,
    ): Long {
        val startEpoch = start.toEpochDay()
        val endEpoch = end.toEpochDay()
        require(endEpoch >= startEpoch) { "Cycle end ($end) must be on or after start ($start)." }

        val now = System.currentTimeMillis()
        return db.withTransaction {
            // Reject if a different existing cycle starts inside [start, end].
            val collidingStart = cycleDao.getAll().firstOrNull { existing ->
                existing.startEpochDay in (startEpoch + 1)..endEpoch
            }
            require(collidingStart == null) {
                "A cycle already starts on epoch day ${collidingStart!!.startEpochDay}, which is inside the new range."
            }
            // Auto-close any cycle that contains [start].
            val containing = cycleDao.getByEpochDay(startEpoch)
            if (containing != null && containing.endEpochDay >= startEpoch) {
                cycleDao.update(containing.copy(endEpochDay = startEpoch - 1))
            }
            cycleDao.insert(
                CycleEntity(
                    startEpochDay = startEpoch,
                    endEpochDay = endEpoch,
                    label = label?.takeIf { it.isNotBlank() },
                    createdAtEpochMillis = now,
                ),
            )
        }
    }

    /**
     * Creates the very first cycle (e.g. during onboarding) starting on [start]. Mostly used by
     * [com.anasexpenses.budget.ui.onboarding.OnboardingViewModel].
     */
    suspend fun createInitialCycle(start: LocalDate, end: LocalDate, label: String? = null): Long {
        require(!end.isBefore(start)) { "Cycle end ($end) must be on or after start ($start)." }
        val now = System.currentTimeMillis()
        return cycleDao.insert(
            CycleEntity(
                startEpochDay = start.toEpochDay(),
                endEpochDay = end.toEpochDay(),
                label = label?.takeIf { it.isNotBlank() },
                createdAtEpochMillis = now,
            ),
        )
    }

    suspend fun updateCycle(entity: CycleEntity) {
        require(entity.endEpochDay >= entity.startEpochDay)
        cycleDao.update(entity)
    }

    /** Refuses to delete the only cycle. Returns true on success. */
    suspend fun deleteCycle(id: Long): Boolean {
        if (cycleDao.count() <= 1) return false
        cycleDao.deleteById(id)
        return true
    }
}
