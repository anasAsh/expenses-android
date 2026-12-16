package com.anasexpenses.budget.ui.transactions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.AccountRepository
import com.anasexpenses.budget.data.CategoryRepository
import com.anasexpenses.budget.data.CycleRepository
import com.anasexpenses.budget.data.TransactionRepository
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.domain.money.JodMoney
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class TransactionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    categoryRepository: CategoryRepository,
    cycleRepository: CycleRepository,
    accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    /** When non-null, list is restricted to this category for the selected cycle. */
    val filterCategoryId: Long? =
        savedStateHandle.get<Long>("categoryId")?.takeIf { it > 0L }

    /** When non-null, list is restricted to this account (across the selected cycle). */
    val filterAccountId: Long? =
        savedStateHandle.get<Long>("accountId")?.takeIf { it > 0L }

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

    /** All transactions in the current cycle (used for category spend ordering in dropdowns). */
    private val cycleTransactionsAll: StateFlow<List<TransactionEntity>> =
        selectedCycle
            .flatMapLatest { cycle ->
                if (cycle == null) flowOf(emptyList())
                else transactionRepository.observeTransactionsInCycle(cycle.id)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val transactions: StateFlow<List<TransactionEntity>> =
        cycleTransactionsAll
            .map { list ->
                val cid = filterCategoryId
                val aid = filterAccountId
                val filtered = list.asSequence()
                    .let { if (cid != null) it.filter { t -> t.categoryId == cid } else it }
                    .let { if (aid != null) it.filter { t -> t.accountId == aid || t.transferAccountId == aid } else it }
                    .toList()
                filtered.sortedWith(
                    compareByDescending<TransactionEntity> { it.dateEpochDay }
                        .thenByDescending { it.timeSecondOfDay }
                        .thenByDescending { it.id },
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** All accounts (global, not cycle-scoped). Used to render account names on rows. */
    val accounts: StateFlow<List<AccountEntity>> =
        (if (FeatureFlags.ACCOUNTS_ENABLED) accountRepository.observeAccounts() else flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val categoriesRaw: StateFlow<List<CategoryEntity>> =
        selectedCycle
            .flatMapLatest { cycle ->
                if (cycle == null) flowOf(emptyList())
                else categoryRepository.observeCycle(cycle.id)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Sorted by number of categorized transactions in this cycle (highest first). */
    val categories: StateFlow<List<CategoryEntity>> =
        combine(cycleTransactionsAll, categoriesRaw) { txns, cats ->
            val transactionCountById = txns
                .filter {
                    it.categoryId != null &&
                        it.categoryId!! > 0L &&
                        it.status != TxStatus.DISMISSED
                }
                .groupBy { it.categoryId!! }
                .mapValues { (_, list) -> list.size }
            cats.sortedWith(
                compareByDescending<CategoryEntity> { transactionCountById[it.id] ?: 0 }
                    .thenBy { it.name.lowercase(Locale.getDefault()) },
            )
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun insertManualEntry(
        merchant: String,
        amountJodText: String,
        categoryId: Long?,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val cycle = selectedCycle.value
            if (cycle == null) {
                withContext(Dispatchers.Main.immediate) { onResult(false) }
                return@launch
            }
            val milli = runCatching {
                JodMoney.parseToMilliJod(amountJodText.trim().replace(',', '.'))
            }.getOrNull()
            val ok =
                !merchant.isBlank() &&
                    milli != null &&
                    milli > 0L &&
                    runCatching {
                        transactionRepository.insertManualEntry(
                            merchant.trim(),
                            milli,
                            categoryId,
                            cycle.id,
                        )
                    }.getOrDefault(false)
            withContext(Dispatchers.Main.immediate) {
                onResult(ok)
            }
        }
    }

    fun assignCategory(
        transactionId: Long,
        categoryId: Long,
        createRule: Boolean,
        backApply: Boolean,
    ) {
        viewModelScope.launch {
            transactionRepository.assignCategoryAndOptionalRule(
                transactionId = transactionId,
                categoryId = categoryId,
                createRule = createRule,
                backApplyUncategorizedSameCycle = backApply,
            )
        }
    }
}

