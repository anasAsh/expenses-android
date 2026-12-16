package com.anasexpenses.budget.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.CategoryRepository
import com.anasexpenses.budget.data.CopyResult
import com.anasexpenses.budget.data.CycleRepository
import com.anasexpenses.budget.data.TransactionRepository
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import com.anasexpenses.budget.domain.budget.BudgetRollup
import com.anasexpenses.budget.domain.money.JodMoney
import com.anasexpenses.budget.ui.home.CategorySpendRow
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val cycleRepository: CycleRepository,
    transactionRepository: TransactionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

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
        onDuplicateName: () -> Unit = {},
        onResult: (Boolean) -> Unit,
    ) {
        val n = name.trim()
        if (n.isEmpty()) { onResult(false); return }
        val milli = try {
            JodMoney.parseToMilliJod(targetText.trim())
        } catch (_: Exception) { onResult(false); return }
        if (milli <= 0L) { onResult(false); return }
        viewModelScope.launch {
            val cycleId = selectedCycle.value?.id ?: run { onResult(false); return@launch }
            if (categoryRepository.categoryNameExists(cycleId, n)) { onDuplicateName(); return@launch }
            categoryRepository.addCategory(cycleId, n, milli, excludedFromSpend)
            onResult(true)
        }
    }

    fun deleteCategory(categoryId: Long, onDone: () -> Unit) {
        viewModelScope.launch {
            categoryRepository.deleteCategory(categoryId)
            onDone()
        }
    }

    fun copyFromLastCycle(onResult: (CopyResult) -> Unit) {
        viewModelScope.launch {
            val cycleId = selectedCycle.value?.id ?: return@launch
            val result = categoryRepository.copyCategoriesFromPreviousCycle(cycleId)
            onResult(result)
        }
    }
}
