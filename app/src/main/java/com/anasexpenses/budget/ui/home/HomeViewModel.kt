package com.anasexpenses.budget.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.AccountRepository
import com.anasexpenses.budget.data.CategoryRepository
import com.anasexpenses.budget.data.CopyResult
import com.anasexpenses.budget.data.CycleRepository
import com.anasexpenses.budget.data.TransactionRepository
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.domain.alerts.PredictiveEvaluator
import com.anasexpenses.budget.domain.budget.BudgetRollup
import com.anasexpenses.budget.domain.money.JodMoney
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategorySpendRow(
    val category: CategoryEntity,
    val spentMilliJod: Long,
    /** Non-dismissed transactions in this category for the visible cycle. */
    val transactionCount: Int,
)

/** Sum of cycle targets and spend for categories that count toward the cycle plan (!excluded, target > 0). */
data class CycleBudgetSummary(
    val totalTargetMilliJod: Long,
    val includedSpentMilliJod: Long,
) {
    val remainingMilliJod: Long get() = totalTargetMilliJod - includedSpentMilliJod
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val cycleRepository: CycleRepository,
    private val transactionRepository: TransactionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    accountRepository: AccountRepository,
) : ViewModel() {

    /** All accounts (global). Used to label transfer rows with the destination name. */
    val accounts: StateFlow<List<AccountEntity>> =
        (if (FeatureFlags.ACCOUNTS_ENABLED) accountRepository.observeAccounts() else flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // On launch, anchor to the cycle that contains today (if any). A previously-persisted
        // selection becomes stale once a new cycle is started — auto-advance to the open cycle.
        viewModelScope.launch {
            val current = cycleRepository.getCurrent()
            val persisted = userPreferencesRepository.selectedCycleId.first()
            if (current != null && persisted != current.id) {
                userPreferencesRepository.setSelectedCycleId(current.id)
            }
        }
    }

    val selectedCycle: StateFlow<CycleEntity?> =
        combine(
            userPreferencesRepository.selectedCycleId,
            cycleRepository.observeAll(),
        ) { selectedId, cycles ->
            val byId = cycles.associateBy { it.id }
            selectedId?.let { byId[it] }
                ?: cycles.firstOrNull { LocalDate.now().toEpochDay() in it.startEpochDay..it.endEpochDay }
                ?: cycles.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val cycles: StateFlow<List<CycleEntity>> =
        cycleRepository.observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val rows: StateFlow<List<CategorySpendRow>> =
        selectedCycle.flatMapLatest { cycle ->
            if (cycle == null) {
                flowOf(emptyList())
            } else {
                combine(
                    categoryRepository.observeCycle(cycle.id),
                    transactionRepository.observeTransactionsInCycle(cycle.id),
                ) { categories: List<CategoryEntity>, transactions: List<TransactionEntity> ->
                    categories.map { c ->
                        val txnsForCat = transactions.filter {
                            it.categoryId == c.id && it.status != TxStatus.DISMISSED
                        }
                        CategorySpendRow(
                            c,
                            txnsForCat.sumOf { BudgetRollup.signedAmountMilliJod(it) },
                            txnsForCat.size,
                        )
                    }.sortedWith(
                        compareByDescending<CategorySpendRow> { it.transactionCount }
                            .thenBy { it.category.name.lowercase(Locale.getDefault()) },
                    )
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cycleBudgetSummary: StateFlow<CycleBudgetSummary> =
        rows.map { list ->
            var target = 0L
            var spent = 0L
            for (row in list) {
                val c = row.category
                val t = c.monthlyTargetMilliJod
                if (!c.excludedFromSpend && t > 0L) {
                    target += t
                    spent += row.spentMilliJod
                }
            }
            CycleBudgetSummary(totalTargetMilliJod = target, includedSpentMilliJod = spent)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            CycleBudgetSummary(0L, 0L),
        )

    /** Non-dismissed transactions in the visible cycle, ordered newest-first. Drives the Home list. */
    val cycleTransactions: StateFlow<List<TransactionEntity>> =
        selectedCycle.flatMapLatest { cycle ->
            if (cycle == null) flowOf(emptyList()) else
                transactionRepository.observeTransactionsInCycle(cycle.id).map { transactions ->
                    transactions
                        .filter { it.status != TxStatus.DISMISSED }
                        .sortedWith(
                            compareByDescending<TransactionEntity> { it.dateEpochDay }
                                .thenByDescending { it.timeSecondOfDay }
                                .thenByDescending { it.id },
                        )
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Spend in non-transfer transactions with no category (non-dismissed), signed milli-JOD. */
    val unassignedSpendMilliJod: StateFlow<Long> =
        selectedCycle.flatMapLatest { cycle ->
            if (cycle == null) flowOf(0L) else
                transactionRepository.observeTransactionsInCycle(cycle.id).map { transactions ->
                    transactions
                        .filter {
                            it.categoryId == null &&
                                it.transferAccountId == null &&
                                it.status != TxStatus.DISMISSED
                        }
                        .sumOf { BudgetRollup.signedAmountMilliJod(it) }
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /** Daily spend buckets across the visible cycle. Index 0 = first day of cycle. */
    val dailyBurnDown: StateFlow<List<Long>> =
        selectedCycle.flatMapLatest { cycle ->
            if (cycle == null) flowOf(emptyList()) else
                transactionRepository.observeTransactionsInCycle(cycle.id).map { transactions ->
                    val days = (cycle.endEpochDay - cycle.startEpochDay + 1L).toInt().coerceAtLeast(1)
                    val buckets = LongArray(days)
                    for (t in transactions) {
                        if (t.status == TxStatus.DISMISSED) continue
                        val idx = (t.dateEpochDay - cycle.startEpochDay).toInt()
                        if (idx in 0 until days) {
                            buckets[idx] += BudgetRollup.signedAmountMilliJod(t)
                        }
                    }
                    buckets.toList()
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Linear cycle-end projection at today's pace.
     * Returns [Long.MIN_VALUE] when today is outside the visible cycle, or when the cycle is too
     * young (≤ 6 days in) for a stable extrapolation — front-loaded spend (rent, subscriptions)
     * would otherwise produce wildly pessimistic "Over pace" pills in the first week.
     */
    val projectedCycleEndSpend: StateFlow<Long> =
        combine(cycleBudgetSummary, selectedCycle) { summary, cycle ->
            if (cycle == null) return@combine Long.MIN_VALUE
            val today = LocalDate.now().toEpochDay()
            if (today !in cycle.startEpochDay..cycle.endEpochDay) return@combine Long.MIN_VALUE
            val dayOfCycle = (today - cycle.startEpochDay + 1L).toInt()
            val daysInCycle = (cycle.endEpochDay - cycle.startEpochDay + 1L).toInt().coerceAtLeast(1)
            if (dayOfCycle < PROJECTION_MIN_DAY) return@combine Long.MIN_VALUE
            PredictiveEvaluator.projectedMonthEndSpend(
                currentSpendMilli = summary.includedSpentMilliJod,
                dayOfMonth = dayOfCycle,
                daysInMonth = daysInCycle,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Long.MIN_VALUE)

    private companion object {
        /** Don't show "Over pace" until at least this many days into the cycle. */
        const val PROJECTION_MIN_DAY = 7
    }

    /** Number of transactions flagged needs-review in the selected cycle. */
    val needsReviewCount: StateFlow<Int> =
        selectedCycle.flatMapLatest { cycle ->
            if (cycle == null) flowOf(0)
            else transactionRepository.observeNeedsReviewCountInCycle(cycle.id)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** True when the cycle immediately preceding the selected one has any categories. */
    val previousCycleHasCategories: StateFlow<Boolean> =
        selectedCycle
            .map { it?.id }
            .distinctUntilChanged()
            .map { id -> id != null && categoryRepository.previousCycleHasCategories(id) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun addCategory(
        name: String,
        targetText: String,
        excludedFromSpend: Boolean,
        onResult: (Boolean) -> Unit,
    ) {
        val n = name.trim()
        if (n.isEmpty()) { onResult(false); return }
        val milli = try {
            JodMoney.parseToMilliJod(targetText.trim())
        } catch (_: Exception) { onResult(false); return }
        if (milli <= 0L) { onResult(false); return }
        viewModelScope.launch {
            val cycleId = selectedCycle.value?.id ?: run {
                onResult(false)
                return@launch
            }
            if (categoryRepository.categoryNameExists(cycleId, n)) { onResult(false); return@launch }
            categoryRepository.addCategory(cycleId, n, milli, excludedFromSpend)
            onResult(true)
        }
    }

    /** Updates the selected cycle (UI focus only — does not start a new cycle). */
    suspend fun selectCycle(cycleId: Long) {
        userPreferencesRepository.setSelectedCycleId(cycleId)
    }

    fun deleteCategory(categoryId: Long, onDone: () -> Unit) {
        viewModelScope.launch {
            categoryRepository.deleteCategory(categoryId)
            onDone()
        }
    }

    /**
     * Copies the previous cycle's categories into the selected (or supplied) cycle. Always
     * destructive: drops the target's categories first, then re-links any in-cycle transactions
     * to the new id of a category that has the same name.
     */
    fun copyFromLastCycle(targetCycleId: Long? = null, onResult: (CopyResult) -> Unit) {
        viewModelScope.launch {
            val cycleId = targetCycleId ?: selectedCycle.value?.id ?: return@launch
            val result = categoryRepository.copyCategoriesFromPreviousCycle(cycleId)
            onResult(result)
        }
    }

    /** Updates a cycle's start/end (and optional label). Caller validates dates. */
    fun updateCycle(
        cycleId: Long,
        start: LocalDate,
        end: LocalDate,
        label: String?,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val current = cycleRepository.getById(cycleId)
            if (current == null) { onResult(false); return@launch }
            val ok = runCatching {
                cycleRepository.updateCycle(
                    current.copy(
                        startEpochDay = start.toEpochDay(),
                        endEpochDay = end.toEpochDay(),
                        label = label?.takeIf { it.isNotBlank() },
                    ),
                )
            }.isSuccess
            onResult(ok)
        }
    }

    /** Deletes a cycle. Refuses to delete the last remaining cycle. */
    fun deleteCycle(cycleId: Long, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = cycleRepository.deleteCycle(cycleId)
            onResult(ok)
        }
    }

    /**
     * Manual transaction add from Home's FAB. Lands on today's date clamped to the selected
     * cycle (so the row is always visible to the user).
     */
    fun insertManualEntry(
        merchant: String,
        amountJodText: String,
        categoryId: Long?,
        accountId: Long? = null,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val cycleId = selectedCycle.value?.id
            if (cycleId == null) { onResult(false); return@launch }
            val milli = runCatching {
                JodMoney.parseToMilliJod(amountJodText.trim().replace(',', '.'))
            }.getOrNull()
            val ok = !merchant.isBlank() && milli != null && milli > 0L &&
                runCatching {
                    transactionRepository.insertManualEntry(merchant.trim(), milli, categoryId, cycleId, accountId)
                }.getOrDefault(false)
            onResult(ok)
        }
    }
}
