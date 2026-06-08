package com.anasexpenses.budget.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.AccountRepository
import com.anasexpenses.budget.data.CycleRepository
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AccountSummary(
    val account: AccountEntity,
    val identifiers: List<AccountIdentifierEntity>,
    val spendMilliJod: Long,
)

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val cycleRepository: CycleRepository,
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

    private val refreshTrigger = MutableStateFlow(0)

    val accounts: StateFlow<List<AccountSummary>> = combine(
        accountRepository.observeAccounts(),
        accountRepository.observeAllIdentifiers(),
        selectedCycle,
        refreshTrigger,
    ) { accs, ids, cycle, _ ->
        val identifiersByAccount = ids.groupBy { it.accountId }
        accs.map { a ->
            val spend = if (cycle == null) 0L
            else accountRepository.sumSpendForAccount(a.id, cycle.startEpochDay, cycle.endEpochDay)
            AccountSummary(
                account = a,
                identifiers = identifiersByAccount[a.id].orEmpty(),
                spendMilliJod = spend,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedAccountId = MutableStateFlow<Long?>(null)

    val selectedAccountTransactions: StateFlow<List<TransactionEntity>> = combine(
        selectedAccountId,
        selectedCycle,
    ) { accountId, cycle -> accountId to cycle }
        .flatMapLatest { (accountId, cycle) ->
            if (accountId == null || cycle == null) flowOf(emptyList())
            else accountRepository.observeTransactionsForAccount(accountId, cycle.startEpochDay, cycle.endEpochDay)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectAccount(accountId: Long?) {
        selectedAccountId.value = accountId
    }

    fun refresh() {
        refreshTrigger.value = refreshTrigger.value + 1
    }

    fun deleteAccount(accountId: Long, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val rows = accountRepository.deleteAccount(accountId)
            refresh()
            onResult(rows > 0)
        }
    }
}
