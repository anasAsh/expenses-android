package com.anasexpenses.budget.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.AccountRepository
import com.anasexpenses.budget.data.CycleRepository
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import com.anasexpenses.budget.domain.account.AccountBalance
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One row on the Accounts screen. */
data class AccountSummary(
    val account: AccountEntity,
    val identifiers: List<AccountIdentifierEntity>,
    /** Outgoing spend on this account in the visible cycle (milli-JOD). Refunds are pre-netted. */
    val spendMilliJod: Long,
    /** Incoming transfer amount (e.g. cash deposits via ATM withdrawals) in the cycle. */
    val incomingTransfersMilliJod: Long,
) {
    val runningBalanceMilliJod: Long
        get() = AccountBalance.runningBalanceMilliJod(
            openingBalanceMilliJod = account.openingBalanceMilliJod,
            spendMilliJod = spendMilliJod,
            incomingTransfersMilliJod = incomingTransfersMilliJod,
        )
}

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

    /**
     * Joined view of (accounts, identifiers, sums-per-cycle). Sums are recomputed via a manual
     * trigger — refresh() — which we fire on the cycle changing and on add/delete. The DAO query
     * is suspend (no Flow) because per-account sums are cheap and bursty observation isn't
     * worth the join complexity for v1.
     */
    private val refreshTrigger = MutableStateFlow(0)

    val accounts: StateFlow<List<AccountSummary>> = combine(
        accountRepository.observeAccounts(),
        accountRepository.observeAllIdentifiers(),
        selectedCycle,
        refreshTrigger,
    ) { accs, ids, cycle, _ ->
        val identifiersByAccount = ids.groupBy { it.accountId }
        accs.map { a ->
            val spend: Long
            val incoming: Long
            if (cycle == null) {
                spend = 0L
                incoming = 0L
            } else {
                spend = accountRepository.sumSpendForAccount(a.id, cycle.startEpochDay, cycle.endEpochDay)
                incoming = accountRepository.sumIncomingTransfers(a.id, cycle.startEpochDay, cycle.endEpochDay)
            }
            AccountSummary(
                account = a,
                identifiers = identifiersByAccount[a.id].orEmpty(),
                spendMilliJod = spend,
                incomingTransfersMilliJod = incoming,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val defaultCashAccountId: StateFlow<Long?> = userPreferencesRepository.defaultCashAccountId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() {
        refreshTrigger.value = refreshTrigger.value + 1
    }

    /**
     * Delete an account. Refuses to delete the row that's currently flagged as the default
     * cash account (the parser falls back to "first account in the table" which would silently
     * change behavior). Returns true on success.
     */
    fun deleteAccount(accountId: Long, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val defaultId = userPreferencesRepository.defaultCashAccountId.first()
                ?: accountRepository.firstAccountId()
            if (accountId == defaultId) {
                onResult(false)
                return@launch
            }
            val rows = accountRepository.deleteAccount(accountId)
            refresh()
            onResult(rows > 0)
        }
    }
}
