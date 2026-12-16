package com.anasexpenses.budget.data

import androidx.room.withTransaction
import com.anasexpenses.budget.alerts.BudgetAlertCoordinator
import com.anasexpenses.budget.data.local.BudgetDatabase
import com.anasexpenses.budget.data.local.dao.AlertEventDao
import com.anasexpenses.budget.data.local.dao.CategoryDao
import com.anasexpenses.budget.data.local.dao.CycleDao
import com.anasexpenses.budget.data.local.dao.RuleDao
import com.anasexpenses.budget.data.local.dao.TransactionDao
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.local.entity.RuleEntity
import com.anasexpenses.budget.data.local.entity.RuleSource
import com.anasexpenses.budget.domain.category.DefaultCategorySeeds
import com.anasexpenses.budget.domain.merchant.MerchantRuleSeeds
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CategoryRepository @Inject constructor(
    private val db: BudgetDatabase,
    private val categoryDao: CategoryDao,
    private val cycleDao: CycleDao,
    private val transactionDao: TransactionDao,
    private val alertEventDao: AlertEventDao,
    private val ruleDao: RuleDao,
    private val alertCoordinator: BudgetAlertCoordinator,
) {
    fun observeCycle(cycleId: Long) = categoryDao.observeByCycle(cycleId)

    suspend fun getById(id: Long): CategoryEntity? = categoryDao.getById(id)

    suspend fun getByCycle(cycleId: Long): List<CategoryEntity> = categoryDao.getByCycle(cycleId)

    /**
     * If [cycleId]'s cycle has no categories yet, inserts [DefaultCategorySeeds] once.
     * Safe to call repeatedly.
     */
    suspend fun ensureDefaultCategoriesForCycle(cycleId: Long) {
        if (categoryDao.getByCycle(cycleId).isNotEmpty()) return
        val now = System.currentTimeMillis()
        db.withTransaction {
            for (row in DefaultCategorySeeds.rows) {
                categoryDao.insert(
                    CategoryEntity(
                        cycleId = cycleId,
                        name = row.name,
                        monthlyTargetMilliJod = row.monthlyTargetMilliJod,
                        excludedFromSpend = row.excludedFromSpend,
                        createdAtEpochMillis = now,
                    ),
                )
            }
        }
        alertCoordinator.refreshAlerts(cycleId)
    }

    /**
     * Inserts or replaces merchant rules for [MerchantRuleSeeds] against categories in [cycleId]
     * matched by **exact** category name. Skips a seed if that category name is missing in the
     * cycle. Idempotent per token ([RuleDao.insertReplace]).
     */
    suspend fun ensureMerchantRuleSeedsForCycle(cycleId: Long) {
        val cats = categoryDao.getByCycle(cycleId)
        val idByName = cats.associateBy({ it.name }, { it.id })
        val now = System.currentTimeMillis()
        for ((token, defaultCategoryName) in MerchantRuleSeeds.pairs) {
            val categoryId = idByName[defaultCategoryName] ?: continue
            ruleDao.insertReplace(
                RuleEntity(
                    merchantToken = token,
                    categoryId = categoryId,
                    source = RuleSource.SEED,
                    createdAtEpochMillis = now,
                ),
            )
        }
    }

    /** True when [cycleId] already has a category called [name] (ignoring case and edge spaces). */
    suspend fun categoryNameExists(cycleId: Long, name: String): Boolean =
        categoryDao.getByCycle(cycleId).any { it.name.trim().equals(name.trim(), ignoreCase = true) }

    suspend fun addCategory(
        cycleId: Long,
        name: String,
        monthlyTargetMilliJod: Long,
        excludedFromSpend: Boolean,
    ): Long {
        val entity = CategoryEntity(
            cycleId = cycleId,
            name = name,
            monthlyTargetMilliJod = monthlyTargetMilliJod,
            excludedFromSpend = excludedFromSpend,
            createdAtEpochMillis = System.currentTimeMillis(),
        )
        return categoryDao.insert(entity)
    }

    suspend fun updateCategory(entity: CategoryEntity) {
        categoryDao.update(entity)
        alertCoordinator.refreshAlerts(entity.cycleId)
    }

    suspend fun sumIncludedTargetsMilli(cycleId: Long): Long =
        categoryDao.sumTargetsIncludedForCycle(cycleId)

    /**
     * Removes the category and clears its id on **all** transactions (any cycle).
     * Drops merchant rules and alert history rows for this category id.
     */
    suspend fun deleteCategory(categoryId: Long) {
        val cat = categoryDao.getById(categoryId) ?: return
        val now = System.currentTimeMillis()
        db.withTransaction {
            transactionDao.clearCategoryAssignments(categoryId, now)
            alertEventDao.deleteByCategoryId(categoryId)
            ruleDao.deleteByCategoryId(categoryId)
            categoryDao.deleteById(categoryId)
        }
        alertCoordinator.refreshAlerts(cat.cycleId)
    }

    /**
     * Whether the cycle immediately before [targetCycleId] has any categories. UI uses this to
     * enable/disable the "Copy from last cycle" affordances.
     */
    suspend fun previousCycleHasCategories(targetCycleId: Long): Boolean {
        val target = cycleDao.getById(targetCycleId) ?: return false
        val prev = cycleDao.getPrevious(target.startEpochDay) ?: return false
        return categoryDao.getByCycle(prev.id).isNotEmpty()
    }

    /**
     * Explicit "Copy from last cycle" action. Always runs as a destructive replace: deletes the
     * target cycle's categories, inserts copies from the immediately-preceding cycle, and re-links
     * any in-cycle transactions whose category id matched a deleted row by name. Categories that
     * don't exist in the source cycle are dropped (their transactions are left orphaned with
     * [com.anasexpenses.budget.data.local.entity.TransactionEntity.categoryId] dangling — the UI
     * treats those as uncategorized).
     */
    suspend fun copyCategoriesFromPreviousCycle(targetCycleId: Long): CopyResult {
        val target = cycleDao.getById(targetCycleId) ?: return EmptyCopyResult
        val source = cycleDao.getPrevious(target.startEpochDay) ?: return EmptyCopyResult
        val sourceRows = categoryDao.getByCycle(source.id)
        if (sourceRows.isEmpty()) {
            return CopyResult(
                sourceCycleId = source.id,
                copiedCount = 0,
                replacedExistingCount = 0,
                relinkedTransactionCount = 0,
            )
        }

        val now = System.currentTimeMillis()
        var relinked = 0
        var replacedExisting = 0
        db.withTransaction {
            val existingByName: Map<String, Long> =
                categoryDao.getByCycle(targetCycleId).associate { it.name to it.id }
            replacedExisting = existingByName.size

            categoryDao.deleteByCycle(targetCycleId)

            val newByName = HashMap<String, Long>(sourceRows.size)
            for (c in sourceRows) {
                val newId = categoryDao.insert(
                    CategoryEntity(
                        cycleId = targetCycleId,
                        name = c.name,
                        monthlyTargetMilliJod = c.monthlyTargetMilliJod,
                        excludedFromSpend = c.excludedFromSpend,
                        createdAtEpochMillis = now,
                    ),
                )
                newByName[c.name] = newId
            }

            for ((name, oldId) in existingByName) {
                val newId = newByName[name] ?: continue
                if (newId == oldId) continue
                relinked += transactionDao.relinkCategoryInRange(
                    oldId = oldId,
                    newId = newId,
                    startEpochDay = target.startEpochDay,
                    endEpochDay = target.endEpochDay,
                    now = now,
                )
            }

            // Repair drift: transactions inside this cycle whose categoryId still points at the
            // source cycle's row (because a stale rule auto-cat'd them) are re-linked to the
            // matching target-cycle row by name.
            for (sourceCat in sourceRows) {
                val newId = newByName[sourceCat.name] ?: continue
                if (sourceCat.id == newId) continue
                relinked += transactionDao.relinkCategoryInRange(
                    oldId = sourceCat.id,
                    newId = newId,
                    startEpochDay = target.startEpochDay,
                    endEpochDay = target.endEpochDay,
                    now = now,
                )
            }
        }

        alertCoordinator.refreshAlerts(targetCycleId)

        return CopyResult(
            sourceCycleId = source.id,
            copiedCount = sourceRows.size,
            replacedExistingCount = replacedExisting,
            relinkedTransactionCount = relinked,
        )
    }

    private val EmptyCopyResult = CopyResult(
        sourceCycleId = -1L,
        copiedCount = 0,
        replacedExistingCount = 0,
        relinkedTransactionCount = 0,
    )
}

/** Result of [CategoryRepository.copyCategoriesFromPreviousCycle] for UI feedback. */
data class CopyResult(
    val sourceCycleId: Long,
    val copiedCount: Int,
    val replacedExistingCount: Int,
    val relinkedTransactionCount: Int,
)
