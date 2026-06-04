package com.anasexpenses.budget.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountIdentifierDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplace(entity: AccountIdentifierEntity): Long

    @Query("SELECT * FROM account_identifiers WHERE identifier = :identifier LIMIT 1")
    suspend fun getByIdentifier(identifier: String): AccountIdentifierEntity?

    @Query("SELECT * FROM account_identifiers WHERE account_id = :accountId ORDER BY identifier ASC")
    fun observeByAccount(accountId: Long): Flow<List<AccountIdentifierEntity>>

    @Query("SELECT * FROM account_identifiers ORDER BY identifier ASC")
    fun observeAll(): Flow<List<AccountIdentifierEntity>>

    @Query("DELETE FROM account_identifiers WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM account_identifiers WHERE account_id = :accountId")
    suspend fun deleteByAccount(accountId: Long): Int
}
