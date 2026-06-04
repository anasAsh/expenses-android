package com.anasexpenses.budget.ui.accounts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.AccountRepository
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import com.anasexpenses.budget.data.local.entity.AccountKind
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import com.anasexpenses.budget.domain.money.JodMoney
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class AccountEditUiState {
    data object Loading : AccountEditUiState()
    data object NotFound : AccountEditUiState()
    /** Editing an existing row OR creating a new one (entity == null in the create case). */
    data class Ready(
        val entity: AccountEntity?,
        val identifiers: List<AccountIdentifierEntity>,
        val isDefaultCashAccount: Boolean,
    ) : AccountEditUiState()
}

sealed class AccountSaveResult {
    data class Success(val id: Long) : AccountSaveResult()
    data object InvalidName : AccountSaveResult()
    data object InvalidOpeningBalance : AccountSaveResult()
}

sealed class IdentifierAddResult {
    data object Success : IdentifierAddResult()
    data object InvalidFormat : IdentifierAddResult()
    data object AlreadyInUse : IdentifierAddResult()
}

@HiltViewModel
class AccountEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val accountRepository: AccountRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    /** When < 0 (or 0) the screen is in create mode. */
    val accountId: Long = savedStateHandle.get<Long>("accountId") ?: -1L

    /** Identifiers seen in SMS but not yet bound to any account; for the suggestions row. */
    val unmappedSuggestions: StateFlow<List<String>> = accountRepository.observeUnmappedSmsIdentifiers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val uiState: StateFlow<AccountEditUiState> =
        flow {
            emit(AccountEditUiState.Loading)
            if (accountId <= 0L) {
                emit(AccountEditUiState.Ready(entity = null, identifiers = emptyList(), isDefaultCashAccount = false))
            } else {
                val a = accountRepository.getAccount(accountId)
                if (a == null) {
                    emit(AccountEditUiState.NotFound)
                } else {
                    combine(
                        accountRepository.observeIdentifiersForAccount(accountId),
                        userPreferencesRepository.defaultCashAccountId,
                    ) { ids, defaultId ->
                        val resolvedDefault = defaultId ?: accountRepository.firstAccountId()
                        AccountEditUiState.Ready(
                            entity = a,
                            identifiers = ids,
                            isDefaultCashAccount = resolvedDefault == accountId,
                        )
                    }.collect { emit(it) }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountEditUiState.Loading)

    fun save(
        name: String,
        kind: String,
        openingBalanceText: String,
        pendingIdentifiers: List<String> = emptyList(),
        onResult: (AccountSaveResult) -> Unit,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            onResult(AccountSaveResult.InvalidName)
            return
        }
        val resolvedKind = when (kind) {
            AccountKind.BANK, AccountKind.CARD, AccountKind.CASH -> kind
            else -> AccountKind.BANK
        }
        val openingMilli: Long = run {
            val s = openingBalanceText.trim()
            if (s.isEmpty()) return@run 0L
            val v = runCatching { JodMoney.parseToMilliJod(s.replace(',', '.')) }.getOrNull()
            if (v == null || v < 0L) {
                onResult(AccountSaveResult.InvalidOpeningBalance)
                return
            }
            v
        }
        viewModelScope.launch {
            val newId = if (accountId <= 0L) {
                accountRepository.addAccount(
                    name = trimmed,
                    kind = resolvedKind,
                    openingBalanceMilliJod = openingMilli,
                )
            } else {
                val current = accountRepository.getAccount(accountId) ?: run {
                    onResult(AccountSaveResult.InvalidName)
                    return@launch
                }
                accountRepository.updateAccount(
                    current.copy(
                        name = trimmed,
                        kind = resolvedKind,
                        openingBalanceMilliJod = openingMilli,
                    ),
                )
                accountId
            }
            // Persist any identifiers the user queued up during create. Only applies when the
            // resolved kind allows identifiers; CASH accounts ignore the buffer.
            if (AccountKind.hasIdentifiers(resolvedKind)) {
                pendingIdentifiers.forEach { ident ->
                    runCatching { accountRepository.mapIdentifier(ident, newId) }
                }
            }
            onResult(AccountSaveResult.Success(newId))
        }
    }

    /**
     * Validates a candidate identifier without persisting it. Used by the create-mode screen
     * to buffer identifiers locally before the account has an id. Returns AlreadyInUse if the
     * identifier is bound to a different account.
     */
    fun validatePendingIdentifier(text: String, onResult: (IdentifierAddResult) -> Unit) {
        val cleaned = text.trim()
        if (cleaned.length != 4 || !cleaned.all { it.isDigit() }) {
            onResult(IdentifierAddResult.InvalidFormat)
            return
        }
        viewModelScope.launch {
            val existing = accountRepository.resolveAccountForIdentifier(cleaned)
            if (existing != null && existing != accountId) {
                onResult(IdentifierAddResult.AlreadyInUse)
                return@launch
            }
            onResult(IdentifierAddResult.Success)
        }
    }

    fun addIdentifier(targetAccountId: Long, text: String, onResult: (IdentifierAddResult) -> Unit) {
        val cleaned = text.trim()
        if (cleaned.length != 4 || !cleaned.all { it.isDigit() }) {
            onResult(IdentifierAddResult.InvalidFormat)
            return
        }
        viewModelScope.launch {
            val existing = accountRepository.resolveAccountForIdentifier(cleaned)
            if (existing != null && existing != targetAccountId) {
                onResult(IdentifierAddResult.AlreadyInUse)
                return@launch
            }
            accountRepository.mapIdentifier(cleaned, targetAccountId)
            onResult(IdentifierAddResult.Success)
        }
    }

    fun deleteIdentifier(identifierId: Long) {
        viewModelScope.launch { accountRepository.deleteIdentifier(identifierId) }
    }

    /**
     * Deletes the current account. Refuses if it's the default cash account — the caller's UI
     * shows a snackbar with [R.string.account_delete_blocked_default] when this returns false.
     */
    fun delete(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            if (accountId <= 0L) {
                onResult(false)
                return@launch
            }
            val defaultId = userPreferencesRepository.defaultCashAccountId.first()
                ?: accountRepository.firstAccountId()
            if (accountId == defaultId) {
                onResult(false)
                return@launch
            }
            val rows = accountRepository.deleteAccount(accountId)
            onResult(rows > 0)
        }
    }
}
