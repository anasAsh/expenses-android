package com.anasexpenses.budget.data

import com.anasexpenses.budget.data.local.entity.AlertThresholdType
import com.anasexpenses.budget.data.local.entity.AlertEventEntity
import com.anasexpenses.budget.domain.category.DefaultCategorySeeds
import com.anasexpenses.budget.domain.merchant.MerchantRuleSeeds
import io.mockk.coVerify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for [CategoryRepository]. Each test constructs a real Room DB (in-memory) and a
 * relaxed [alertCoordinator] mock so we can assert refresh calls without wiring the real
 * scheduler.
 */
class CategoryRepositoryTest : BaseRepoTest() {

    private val repo: CategoryRepository by lazy {
        CategoryRepository(
            db = db,
            categoryDao = db.categoryDao(),
            cycleDao = db.cycleDao(),
            transactionDao = db.transactionDao(),
            alertEventDao = db.alertEventDao(),
            ruleDao = db.ruleDao(),
            alertCoordinator = alertCoordinator,
        )
    }

    // ------------------------------------------------------------------
    // addCategory / getById / observeCycle / getByCycle
    // ------------------------------------------------------------------

    @Test
    fun addCategory_persistsAllFields() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())

        val id = repo.addCategory(
            cycleId = cycleId,
            name = "Coffee",
            monthlyTargetMilliJod = 40_000L,
            excludedFromSpend = false,
        )

        val saved = repo.getById(id)!!
        assertEquals("Coffee", saved.name)
        assertEquals(40_000L, saved.monthlyTargetMilliJod)
        assertEquals(cycleId, saved.cycleId)
        assertFalse(saved.excludedFromSpend)
    }

    @Test
    fun getById_returnsNullForMissingId() = runTest {
        assertNull(repo.getById(99_999L))
    }

    @Test
    fun getByCycle_returnsAllRowsForCycle() = runTest {
        val cycleA = db.cycleDao().insert(Builders.cycle(startEpochDay = 19_000, endEpochDay = 19_030))
        val cycleB = db.cycleDao().insert(Builders.cycle(startEpochDay = 19_031, endEpochDay = 19_060))
        repo.addCategory(cycleA, "A1", 10_000L, false)
        repo.addCategory(cycleA, "A2", 10_000L, false)
        repo.addCategory(cycleB, "B1", 10_000L, false)

        val rowsA = repo.getByCycle(cycleA)
        assertEquals(setOf("A1", "A2"), rowsA.map { it.name }.toSet())
    }

    @Test
    fun observeCycle_emitsCategoriesForOnlyTheGivenCycle() = runTest {
        val cycleA = db.cycleDao().insert(Builders.cycle(startEpochDay = 18_000, endEpochDay = 18_030))
        val cycleB = db.cycleDao().insert(Builders.cycle(startEpochDay = 18_031, endEpochDay = 18_060))
        repo.addCategory(cycleA, "OnlyA", 5_000L, false)
        repo.addCategory(cycleB, "OnlyB", 5_000L, false)

        val emitted = repo.observeCycle(cycleA).first()
        assertEquals(listOf("OnlyA"), emitted.map { it.name })
    }

    // ------------------------------------------------------------------
    // updateCategory
    // ------------------------------------------------------------------

    @Test
    fun updateCategory_persistsChangesAndRefreshesAlerts() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        val id = repo.addCategory(cycleId, "Groceries", 100_000L, false)
        val saved = repo.getById(id)!!

        repo.updateCategory(saved.copy(monthlyTargetMilliJod = 250_000L, excludedFromSpend = true))

        val updated = repo.getById(id)!!
        assertEquals(250_000L, updated.monthlyTargetMilliJod)
        assertTrue(updated.excludedFromSpend)
        coVerify { alertCoordinator.refreshAlerts(cycleId) }
    }

    // ------------------------------------------------------------------
    // sumIncludedTargetsMilli
    // ------------------------------------------------------------------

    @Test
    fun sumIncludedTargetsMilli_excludesFlaggedRowsAndIgnoresOtherCycles() = runTest {
        val cycleA = db.cycleDao().insert(Builders.cycle(startEpochDay = 17_000, endEpochDay = 17_030))
        val cycleB = db.cycleDao().insert(Builders.cycle(startEpochDay = 17_031, endEpochDay = 17_060))
        repo.addCategory(cycleA, "Food", 100_000L, excludedFromSpend = false)
        repo.addCategory(cycleA, "Bills", 50_000L, excludedFromSpend = false)
        repo.addCategory(cycleA, "Savings", 200_000L, excludedFromSpend = true)
        repo.addCategory(cycleB, "OtherCycle", 999_000L, excludedFromSpend = false)

        assertEquals(150_000L, repo.sumIncludedTargetsMilli(cycleA))
    }

    // ------------------------------------------------------------------
    // deleteCategory
    // ------------------------------------------------------------------

    @Test
    fun deleteCategory_removesCategoryAndUnlinksTransactions() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        val catId = repo.addCategory(cycleId, "Coffee", 20_000L, false)
        val txInCycle = db.transactionDao().insert(
            Builders.transaction(categoryId = catId, merchant = "InCycle"),
        )
        val txOtherCycle = db.transactionDao().insert(
            Builders.transaction(
                categoryId = catId,
                merchant = "OutCycle",
                dateEpochDay = Builders.DEFAULT_DAY + 50,
            ),
        )

        repo.deleteCategory(catId)

        assertNull(db.categoryDao().getById(catId))
        // Both transactions across ALL cycles get null category_id.
        assertNull(db.transactionDao().getById(txInCycle)!!.categoryId)
        assertNull(db.transactionDao().getById(txOtherCycle)!!.categoryId)
        coVerify { alertCoordinator.refreshAlerts(cycleId) }
    }

    @Test
    fun deleteCategory_alsoDeletesRulesAndAlertEventsForCategory() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        val catId = repo.addCategory(cycleId, "Subscriptions", 30_000L, false)
        db.ruleDao().insertReplace(Builders.rule(merchantToken = "netflix", categoryId = catId))
        db.alertEventDao().insert(
            AlertEventEntity(
                categoryId = catId,
                cycleId = cycleId,
                thresholdType = AlertThresholdType.T70,
                sentAtEpochMillis = 1_700_000_000_000L,
            ),
        )

        repo.deleteCategory(catId)

        assertNull(db.ruleDao().getByMerchantToken("netflix"))
        assertEquals(
            0,
            db.alertEventDao().countFor(catId, cycleId, AlertThresholdType.T70),
        )
    }

    @Test
    fun deleteCategory_withUnknownId_isNoOpAndDoesNotRefreshAlerts() = runTest {
        // Use a fresh mock so we can assert no interactions happened on it.
        val isolatedCoordinator = io.mockk.mockk<com.anasexpenses.budget.alerts.BudgetAlertCoordinator>(relaxed = true)
        val isolatedRepo = CategoryRepository(
            db = db,
            categoryDao = db.categoryDao(),
            cycleDao = db.cycleDao(),
            transactionDao = db.transactionDao(),
            alertEventDao = db.alertEventDao(),
            ruleDao = db.ruleDao(),
            alertCoordinator = isolatedCoordinator,
        )

        isolatedRepo.deleteCategory(99_999L)

        coVerify(exactly = 0) { isolatedCoordinator.refreshAlerts(any()) }
    }

    // ------------------------------------------------------------------
    // ensureDefaultCategoriesForCycle
    // ------------------------------------------------------------------

    @Test
    fun ensureDefaultCategoriesForCycle_seedsAllRowsWhenEmpty() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())

        repo.ensureDefaultCategoriesForCycle(cycleId)

        val names = repo.getByCycle(cycleId).map { it.name }.toSet()
        val expectedNames = DefaultCategorySeeds.rows.map { it.name }.toSet()
        assertEquals(expectedNames, names)
        coVerify { alertCoordinator.refreshAlerts(cycleId) }
    }

    @Test
    fun ensureDefaultCategoriesForCycle_isIdempotent() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())

        repo.ensureDefaultCategoriesForCycle(cycleId)
        val firstCount = repo.getByCycle(cycleId).size
        repo.ensureDefaultCategoriesForCycle(cycleId)
        val secondCount = repo.getByCycle(cycleId).size

        assertEquals(DefaultCategorySeeds.rows.size, firstCount)
        assertEquals(firstCount, secondCount)
    }

    @Test
    fun ensureDefaultCategoriesForCycle_skipsWhenCategoriesAlreadyExist() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        repo.addCategory(cycleId, "Custom", 1_000L, false)

        repo.ensureDefaultCategoriesForCycle(cycleId)

        val names = repo.getByCycle(cycleId).map { it.name }
        // Only the user's "Custom" should remain — seeds are skipped because non-empty.
        assertEquals(listOf("Custom"), names)
    }

    // ------------------------------------------------------------------
    // ensureMerchantRuleSeedsForCycle
    // ------------------------------------------------------------------

    @Test
    fun ensureMerchantRuleSeedsForCycle_insertsSeedsForMatchingCategoryNames() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        repo.ensureDefaultCategoriesForCycle(cycleId)

        repo.ensureMerchantRuleSeedsForCycle(cycleId)

        // Every seeded pair whose category name exists should now resolve.
        val anySample = MerchantRuleSeeds.pairs.first()
        val rule = db.ruleDao().getByMerchantToken(anySample.first)
        assertNotNull(rule)
        val categoriesByName = repo.getByCycle(cycleId).associateBy { it.name }
        assertEquals(categoriesByName[anySample.second]!!.id, rule!!.categoryId)
    }

    @Test
    fun ensureMerchantRuleSeedsForCycle_isIdempotent() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        repo.ensureDefaultCategoriesForCycle(cycleId)

        repo.ensureMerchantRuleSeedsForCycle(cycleId)
        val first = MerchantRuleSeeds.pairs.first()
        val before = db.ruleDao().getByMerchantToken(first.first)!!

        repo.ensureMerchantRuleSeedsForCycle(cycleId)
        val after = db.ruleDao().getByMerchantToken(first.first)!!

        // Same merchant token still maps to the same category; REPLACE upsert leaves a single row.
        assertEquals(before.categoryId, after.categoryId)
    }

    @Test
    fun ensureMerchantRuleSeedsForCycle_skipsTokensWhoseCategoryIsMissing() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        // Intentionally do NOT seed default categories. With no categories, every seed pair
        // should be skipped.
        repo.ensureMerchantRuleSeedsForCycle(cycleId)

        val anySample = MerchantRuleSeeds.pairs.first()
        assertNull(db.ruleDao().getByMerchantToken(anySample.first))
    }

    // ------------------------------------------------------------------
    // previousCycleHasCategories
    // ------------------------------------------------------------------

    @Test
    fun previousCycleHasCategories_returnsFalseWhenTargetCycleMissing() = runTest {
        assertFalse(repo.previousCycleHasCategories(12_345L))
    }

    @Test
    fun previousCycleHasCategories_returnsFalseWhenNoPriorCycleExists() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle(startEpochDay = 20_000, endEpochDay = 20_030))
        assertFalse(repo.previousCycleHasCategories(cycleId))
    }

    @Test
    fun previousCycleHasCategories_returnsTrueOnlyWhenPriorCycleHasCategories() = runTest {
        val previous = db.cycleDao().insert(Builders.cycle(startEpochDay = 19_000, endEpochDay = 19_030))
        val target = db.cycleDao().insert(Builders.cycle(startEpochDay = 19_031, endEpochDay = 19_060))

        assertFalse(repo.previousCycleHasCategories(target))
        repo.addCategory(previous, "Seeded", 1_000L, false)
        assertTrue(repo.previousCycleHasCategories(target))
    }

    // ------------------------------------------------------------------
    // copyCategoriesFromPreviousCycle
    // ------------------------------------------------------------------

    @Test
    fun copyCategoriesFromPreviousCycle_withNoPriorCycle_returnsEmptyResult() = runTest {
        val target = db.cycleDao().insert(Builders.cycle(startEpochDay = 21_000, endEpochDay = 21_030))

        val result = repo.copyCategoriesFromPreviousCycle(target)

        assertEquals(-1L, result.sourceCycleId)
        assertEquals(0, result.copiedCount)
    }

    @Test
    fun copyCategoriesFromPreviousCycle_replacesTargetCategoriesAndRelinksTransactionsByName() = runTest {
        // Source cycle with two categories.
        val source = db.cycleDao().insert(Builders.cycle(startEpochDay = 22_000, endEpochDay = 22_029))
        repo.addCategory(source, "Groceries", 100_000L, false)
        repo.addCategory(source, "Transport", 50_000L, false)

        // Target cycle has a pre-existing "Groceries" with a transaction pointing at it.
        val target = db.cycleDao().insert(Builders.cycle(startEpochDay = 22_030, endEpochDay = 22_059))
        val oldGroceriesId = repo.addCategory(target, "Groceries", 999L, false)
        val txInTarget = db.transactionDao().insert(
            Builders.transaction(
                categoryId = oldGroceriesId,
                merchant = "InTarget",
                dateEpochDay = 22_040,
            ),
        )

        val result = repo.copyCategoriesFromPreviousCycle(target)

        // 2 categories from source copied.
        assertEquals(2, result.copiedCount)
        // 1 existing target category was replaced ("Groceries").
        assertEquals(1, result.replacedExistingCount)
        assertEquals(source, result.sourceCycleId)
        // The pre-existing target category was deleted and a fresh "Groceries" inserted.
        val newGroceries = db.categoryDao().getByCycleAndName(target, "Groceries")!!
        assertNotEquals(oldGroceriesId, newGroceries.id)
        // The in-range transaction got relinked to the new Groceries id.
        assertEquals(newGroceries.id, db.transactionDao().getById(txInTarget)!!.categoryId)
        assertTrue("expected at least one relinked row", result.relinkedTransactionCount >= 1)
        // Both source category names exist on the target cycle now.
        val targetNames = repo.getByCycle(target).map { it.name }.toSet()
        assertEquals(setOf("Groceries", "Transport"), targetNames)
        coVerify { alertCoordinator.refreshAlerts(target) }
    }

    @Test
    fun copyCategoriesFromPreviousCycle_withEmptySourceCycle_returnsZeroCounts() = runTest {
        val source = db.cycleDao().insert(Builders.cycle(startEpochDay = 23_000, endEpochDay = 23_029))
        val target = db.cycleDao().insert(Builders.cycle(startEpochDay = 23_030, endEpochDay = 23_059))

        val result = repo.copyCategoriesFromPreviousCycle(target)

        assertEquals(source, result.sourceCycleId)
        assertEquals(0, result.copiedCount)
        assertEquals(0, result.replacedExistingCount)
        assertEquals(0, result.relinkedTransactionCount)
    }

    @Test
    fun copyCategoriesFromPreviousCycle_repairsTransactionsStillPointingAtSourceIds() = runTest {
        // Set up: source has "Groceries". Target initially empty. A transaction lives in target's
        // date range but its category_id still references the *source* cycle's Groceries row
        // (e.g. a stale auto-categorization). After copy, that transaction should be relinked to
        // the new in-cycle Groceries row.
        val source = db.cycleDao().insert(Builders.cycle(startEpochDay = 24_000, endEpochDay = 24_029))
        val sourceGroceriesId = repo.addCategory(source, "Groceries", 1_000L, false)
        val target = db.cycleDao().insert(Builders.cycle(startEpochDay = 24_030, endEpochDay = 24_059))
        val drifted = db.transactionDao().insert(
            Builders.transaction(
                categoryId = sourceGroceriesId,
                merchant = "Drift",
                dateEpochDay = 24_040,
            ),
        )

        val result = repo.copyCategoriesFromPreviousCycle(target)

        val newGroceries = db.categoryDao().getByCycleAndName(target, "Groceries")!!
        assertEquals(newGroceries.id, db.transactionDao().getById(drifted)!!.categoryId)
        assertTrue(result.relinkedTransactionCount >= 1)
    }
}
