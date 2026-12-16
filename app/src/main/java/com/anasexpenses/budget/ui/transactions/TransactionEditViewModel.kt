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
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.data.local.entity.TxSource
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.domain.PrdConstants
import com.anasexpenses.budget.domain.dedup.DedupHash
import com.anasexpenses.budget.domain.merchant.MerchantNormalizer
import com.anasexpenses.budget.domain.money.JodMoney
import com.anasexpenses.budget.domain.time.epochMillisFrom
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class TransactionEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val transactionRepository: TransactionRepository,
    categoryRepository: CategoryRepository,
    private val cycleRepository: CycleRepository,
    accountRepository: AccountRepository,
) : ViewModel() {

    val transactionId: Long = checkNotNull(savedStateHandle.get<Long>("id")) {
        "transaction id"
    }

    val transaction: StateFlow<TransactionEntity?> = flow {
        emit(transactionRepository.getTransaction(transactionId))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val accounts: StateFlow<List<AccountEntity>> =
        (if (FeatureFlags.ACCOUNTS_ENABLED) accountRepository.observeAccounts() else flowOf(emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val backApplyCandidateCount: StateFlow<Int> = transaction
        .filterNotNull()
        .flatMapLatest { _ ->
            flow { emit(transactionRepository.countBackApplyCandidatesForTransaction(transactionId)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** How many other uncategorized rows of the same merchant token sit in this cycle. */
    val categoryBackApplyCandidateCount: StateFlow<Int> = transaction
        .filterNotNull()
        .flatMapLatest { _ ->
            flow { emit(transactionRepository.countCategoryBackApplyCandidatesForTransaction(transactionId)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val categories: StateFlow<List<CategoryEntity>> = transaction
        .filterNotNull()
        .flatMapLatest { e ->
            val cycle = cycleRepository.getByEpochDay(e.dateEpochDay)
            if (cycle == null) {
                flowOf(emptyList())
            } else {
                combine(
                    transactionRepository.observeTransactionsInCycle(cycle.id),
                    categoryRepository.observeCycle(cycle.id),
                ) { txns, cats ->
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
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(
        merchantText: String,
        amountJodText: String,
        dateText: String,
        isRefund: Boolean,
        dismissed: Boolean,
        categoryId: Long?,
        accountId: Long?,
        transferAccountId: Long?,
        rememberIdentifier: Boolean,
        backApplyAccountToSiblings: Boolean,
        rememberCategoryRule: Boolean,
        backApplyCategoryToSiblings: Boolean,
        onResult: (Boolean) -> Unit,
    ) {
        val entity = transaction.value
        if (entity == null) {
            onResult(false)
            return
        }
        val merchant = merchantText.trim()
        if (merchant.isEmpty()) {
            onResult(false)
            return
        }
        val milli = try {
            JodMoney.parseToMilliJod(amountJodText.trim())
        } catch (_: Exception) {
            onResult(false)
            return
        }
        if (milli !in 1L..JodMoney.MAX_ENTRY_MILLI_JOD) {
            onResult(false)
            return
        }
        val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
        if (date == null) {
            onResult(false)
            return
        }
        val status = if (dismissed) {
            TxStatus.DISMISSED
        } else {
            when (entity.status) {
                TxStatus.DISMISSED -> {
                    if (entity.source == TxSource.MANUAL) {
                        TxStatus.MANUAL
                    } else {
                        if (entity.confidence >= PrdConstants.CONFIDENCE_AUTO_MIN) TxStatus.AUTO else TxStatus.NEEDS_REVIEW
                    }
                }
                TxStatus.NEEDS_REVIEW -> {
                    if (entity.source == TxSource.MANUAL) TxStatus.MANUAL else TxStatus.AUTO
                }
                else -> entity.status
            }
        }
        val secondOfDay = entity.timeSecondOfDay
        val normMerchant = MerchantNormalizer.normalizedMerchant(merchant)
        val token = MerchantNormalizer.merchantToken(merchant)
        val epochDay = date.toEpochDay()
        val zone = ZoneId.systemDefault()
        val dedupHash = DedupHash.hash(
            entity.cardLast4,
            milli,
            epochMillisFrom(epochDay, secondOfDay, zone),
            token,
        )
        // Transfers cannot also carry a category — drop it silently if the UI somehow sent both.
        val finalCategoryId = if (transferAccountId != null) null else categoryId
        val updated = entity.copy(
            merchant = merchant,
            normalizedMerchant = normMerchant,
            normalizedMerchantToken = token,
            amountMilliJod = milli,
            dateEpochDay = epochDay,
            isRefund = isRefund,
            status = status,
            categoryId = finalCategoryId,
            accountId = accountId,
            transferAccountId = transferAccountId,
            timeSecondOfDay = secondOfDay,
            dedupHash = dedupHash,
        )
        viewModelScope.launch {
            transactionRepository.updateTransaction(updated)
            if (accountId != null) {
                transactionRepository.assignAccountAndOptionalIdentifierMapping(
                    transactionId = transactionId,
                    accountId = accountId,
                    createIdentifierMapping = rememberIdentifier,
                    backApplyUnassignedSameCycle = backApplyAccountToSiblings,
                )
            }
            if (finalCategoryId != null && finalCategoryId > 0L &&
                (rememberCategoryRule || backApplyCategoryToSiblings)
            ) {
                transactionRepository.assignCategoryAndOptionalRule(
                    transactionId = transactionId,
                    categoryId = finalCategoryId,
                    createRule = rememberCategoryRule,
                    backApplyUncategorizedSameCycle = backApplyCategoryToSiblings,
                )
            }
            onResult(true)
        }
    }

    fun deleteTransaction(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = transactionRepository.deleteTransaction(transactionId)
            onResult(ok)
        }
    }
}
