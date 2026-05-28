package com.anasexpenses.budget.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: CategoryEntity): Long

    @Query("SELECT * FROM categories WHERE cycle_id = :cycleId ORDER BY name ASC")
    fun observeByCycle(cycleId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE cycle_id = :cycleId ORDER BY name ASC")
    suspend fun getByCycle(cycleId: Long): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query(
        """
        SELECT * FROM categories
        WHERE cycle_id = :cycleId AND name = :name COLLATE NOCASE
        LIMIT 1
        """,
    )
    suspend fun getByCycleAndName(cycleId: Long, name: String): CategoryEntity?

    @Update
    suspend fun update(entity: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplace(entity: CategoryEntity): Long

    @Query(
        """
        SELECT COALESCE(SUM(monthly_target_milli_jod), 0) FROM categories
        WHERE cycle_id = :cycleId AND excluded_from_spend = 0
        """,
    )
    suspend fun sumTargetsIncludedForCycle(cycleId: Long): Long

    @Query("DELETE FROM categories WHERE cycle_id = :cycleId")
    suspend fun deleteByCycle(cycleId: Long)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)
}
