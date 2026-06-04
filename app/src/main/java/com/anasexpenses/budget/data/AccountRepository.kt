package com.anasexpenses.budget.data

import com.anasexpenses.budget.data.local.dao.AccountDao
import com.anasexpenses.budget.data.local.dao.AccountIdentifierDao
import com.anasexpenses.budget.data.local.dao.TransactionDao
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import com.anasexpenses.budget.data.local.entity.AccountKind
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class AccountRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val accountIdentifierDao: AccountIdentifierDao,
    private val transactionDao: TransactionDao,
) {
    fun observeAccounts(): Flow<List<AccountEntity>> = accountDao.observeAll()
    fun observeAllIdentifiers(): Flow<List<AccountIdentifierEntity>> = accountIdentifierDao.observeAll()
    fun observeIdentifiersForAccount(accountId: Long): Flow<List<AccountIdentifierEntity>> =
        accountIdentifierDao.observeByAccount(accountId)

    /** 4-digit identifiers seen in SMS but not yet mapped to any account, frequency-ordered. */
    fun observeUnmappedSmsIdentifiers(): Flow<List<String>> =
        transactionDao.observeUnmappedSmsIdentifiers()

    suspend fun getAccount(id: Long): AccountEntity? = accountDao.getById(id)
    suspend fun getAllAccounts(): List<AccountEntity> = accountDao.getAll()

    /** First account by id; used as a fallback default when no preference is set. */
    suspend fun firstAccountId(): Long? = accountDao.firstId()

    suspend fun addAccount(
        name: String,
        kind: String = AccountKind.BANK,
        openingBalanceMilliJod: Long = 0L,
    ): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Account name must not be empty" }
        return accountDao.insert(
            AccountEntity(
                name = trimmed,
                kind = kind,
                openingBalanceMilliJod = openingBalanceMilliJod,
                createdAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun updateAccount(account: AccountEntity) {
        accountDao.update(account)
    }

    /**
     * Deletes [accountId], clearing it from any transactions that reference it (both as source
     * and as transfer destination). Returns the number of accounts removed (0 or 1).
     */
    suspend fun deleteAccount(accountId: Long): Int {
        val now = System.currentTimeMillis()
        transactionDao.clearAccountAssignments(accountId, now)
        transactionDao.clearTransferDestinations(accountId, now)
        return accountDao.deleteById(accountId)
    }

    /**
     * Persists [identifier] → [accountId]. Idempotent: if the identifier was previously mapped
     * to a different account, the mapping is replaced.
     */
    suspend fun mapIdentifier(identifier: String, accountId: Long) {
        require(identifier.length == 4 && identifier.all { it.isDigit() }) {
            "Identifier must be exactly 4 digits"
        }
        accountIdentifierDao.insertReplace(
            AccountIdentifierEntity(
                accountId = accountId,
                identifier = identifier,
                createdAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteIdentifier(identifierId: Long): Int = accountIdentifierDao.deleteById(identifierId)

    suspend fun resolveAccountForIdentifier(identifier: String?): Long? {
        if (identifier.isNullOrEmpty()) return null
        return accountIdentifierDao.getByIdentifier(identifier)?.accountId
    }

    /** Returns how many `account_id IS NULL` transactions match this identifier in the cycle. */
    suspend fun countBackApplyCandidates(identifier: String, startDay: Long, endDay: Long): Int =
        transactionDao.countBackApplyCandidatesForIdentifier(identifier, startDay, endDay)

    suspend fun backApplyAccountForIdentifier(
        identifier: String,
        accountId: Long,
        startDay: Long,
        endDay: Long,
    ): Int = transactionDao.backApplyAccountForIdentifier(
        identifier = identifier,
        accountId = accountId,
        startDay = startDay,
        endDay = endDay,
        now = System.currentTimeMillis(),
    )

    suspend fun sumSpendForAccount(accountId: Long, startDay: Long, endDay: Long): Long =
        transactionDao.sumSpendForAccountInRange(accountId, startDay, endDay) ?: 0L

    suspend fun sumIncomingTransfers(accountId: Long, startDay: Long, endDay: Long): Long =
        transactionDao.sumIncomingTransfersToAccount(accountId, startDay, endDay) ?: 0L
}
