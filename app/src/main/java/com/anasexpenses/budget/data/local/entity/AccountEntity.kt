package com.anasexpenses.budget.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Optional starting balance in milli-JOD. 0 means "track spend only, no balance". */
    @ColumnInfo(name = "opening_balance_milli_jod") val openingBalanceMilliJod: Long = 0L,
    @ColumnInfo(name = "created_at_epoch_millis") val createdAtEpochMillis: Long,
)
