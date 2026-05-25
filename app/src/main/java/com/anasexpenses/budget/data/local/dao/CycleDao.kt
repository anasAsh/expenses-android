package com.anasexpenses.budget.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.anasexpenses.budget.data.local.entity.CycleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CycleDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: CycleEntity): Long

    @Update
    suspend fun update(entity: CycleEntity)

    @Query("SELECT * FROM cycles ORDER BY start_epoch_day DESC")
    fun observeAll(): Flow<List<CycleEntity>>

    @Query("SELECT * FROM cycles ORDER BY start_epoch_day DESC")
    suspend fun getAll(): List<CycleEntity>

    @Query("SELECT * FROM cycles WHERE id = :id")
    suspend fun getById(id: Long): CycleEntity?

    @Query(
        """
        SELECT * FROM cycles
        WHERE start_epoch_day <= :today AND end_epoch_day >= :today
        ORDER BY start_epoch_day DESC
        LIMIT 1
        """,
    )
    suspend fun getCurrent(today: Long): CycleEntity?

    @Query(
        """
        SELECT * FROM cycles
        WHERE start_epoch_day <= :today AND end_epoch_day >= :today
        ORDER BY start_epoch_day DESC
        LIMIT 1
        """,
    )
    fun observeCurrent(today: Long): Flow<CycleEntity?>

    @Query(
        """
        SELECT * FROM cycles
        WHERE end_epoch_day < :startEpochDay
        ORDER BY start_epoch_day DESC
        LIMIT 1
        """,
    )
    suspend fun getPrevious(startEpochDay: Long): CycleEntity?

    @Query("SELECT COUNT(*) FROM cycles")
    suspend fun count(): Int

    /** Cycle that contains [epochDay] (inclusive on both ends). Null when the day predates the
     *  earliest cycle or falls in a gap (shouldn't happen in normal flow). */
    @Query(
        """
        SELECT * FROM cycles
        WHERE start_epoch_day <= :epochDay AND end_epoch_day >= :epochDay
        ORDER BY start_epoch_day DESC
        LIMIT 1
        """,
    )
    suspend fun getByEpochDay(epochDay: Long): CycleEntity?

    @Query("DELETE FROM cycles WHERE id = :id")
    suspend fun deleteById(id: Long)
}
