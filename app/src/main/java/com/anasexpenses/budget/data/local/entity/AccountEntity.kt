package com.anasexpenses.budget.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /**
     * One of [AccountKind]. Purely UX (controls whether the identifiers section is shown and
     * which icon/label to use); SMS lookup still resolves by the bare 4-digit identifier.
     */
    @ColumnInfo(name = "kind") val kind: String = AccountKind.BANK,
    /** Optional starting balance in milli-JOD. 0 means "track spend only, no balance". */
    @ColumnInfo(name = "opening_balance_milli_jod") val openingBalanceMilliJod: Long = 0L,
    @ColumnInfo(name = "created_at_epoch_millis") val createdAtEpochMillis: Long,
)

object AccountKind {
    const val BANK = "BANK"
    const val CARD = "CARD"
    const val CASH = "CASH"

    /** True for kinds that have card-last4 / account-mask identifiers and benefit from SMS auto-detect. */
    fun hasIdentifiers(kind: String): Boolean = kind == BANK || kind == CARD
}
