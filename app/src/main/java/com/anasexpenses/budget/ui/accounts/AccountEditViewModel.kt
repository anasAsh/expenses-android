package com.anasexpenses.budget.ui.accounts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.AccountRepository
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class AccountEditUiState {
    data object Loading : AccountEditUiState()
    data object NotFound : AccountEditUiState()
    data class Ready(
        val entity: AccountEntity?,
        val identifiers: List<AccountIdentifierEntity>,
    ) : AccountEditUiState()
}

sealed class AccountSaveResult {
    data class Success(val id: Long) : AccountSaveResult()
    data object InvalidName : AccountSaveResult()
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
) : ViewModel() {

    val accountId: Long = savedStateHandle.get<Long>("accountId") ?: -1L

    val unmappedSuggestions: StateFlow<List<String>> = accountRepository.observeUnmappedSmsIdentifiers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val uiState: StateFlow<AccountEditUiState> =
        flow {
            emit(AccountEditUiState.Loading)
            if (accountId <= 0L) {
                emit(AccountEditUiState.Ready(entity = null, identifiers = emptyList()))
            } else {
                val a = accountRepository.getAccount(accountId)
                if (a == null) {
                    emit(AccountEditUiState.NotFound)
                } else {
                    accountRepository.observeIdentifiersForAccount(accountId).collect { ids ->
                        emit(AccountEditUiState.Ready(entity = a, identifiers = ids))
                    }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountEditUiState.Loading)

    fun save(
        name: String,
        pendingIdentifiers: List<String> = emptyList(),
        onResult: (AccountSaveResult) -> Unit,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            onResult(AccountSaveResult.InvalidName)
            return
        }
        viewModelScope.launch {
            val newId = if (accountId <= 0L) {
                accountRepository.addAccount(name = trimmed)
            } else {
                val current = accountRepository.getAccount(accountId) ?: run {
                    onResult(AccountSaveResult.InvalidName)
                    return@launch
                }
                accountRepository.updateAccount(current.copy(name = trimmed))
                accountId
            }
            pendingIdentifiers.forEach { ident ->
                runCatching { accountRepository.mapIdentifier(ident, newId) }
            }
            onResult(AccountSaveResult.Success(newId))
        }
    }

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

    fun delete(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            if (accountId <= 0L) { onResult(false); return@launch }
            val rows = accountRepository.deleteAccount(accountId)
            onResult(rows > 0)
        }
    }
}
