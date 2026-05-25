package com.anasexpenses.budget.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A user-defined budget period. Cycles are non-overlapping and contiguous in normal use:
 * starting a new cycle auto-closes the previous one at `newStart - 1`.
 *
 * `endEpochDay` is inclusive. The "current" cycle is the one containing today.
 */
@Entity(
    tableName = "cycles",
    indices = [
        Index(value = ["start_epoch_day"], unique = true),
    ],
)
data class CycleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "start_epoch_day") val startEpochDay: Long,
    @ColumnInfo(name = "end_epoch_day") val endEpochDay: Long,
    val label: String? = null,
    @ColumnInfo(name = "created_at_epoch_millis") val createdAtEpochMillis: Long,
)
