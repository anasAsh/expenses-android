package com.anasexpenses.budget.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TransactionEntity): Long

    /** Narrow duplicate candidates before Kotlin-side similarity + time window (PRD §4.2.2). */
    @Query(
        """
        SELECT * FROM transactions
        WHERE amount_milli_jod = :amountMilliJod AND date_epoch_day = :dateEpochDay
        """,
    )
    suspend fun findSameDayAndAmount(
        amountMilliJod: Long,
        dateEpochDay: Long,
    ): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE date_epoch_day >= :startEpochDay AND date_epoch_day <= :endEpochDay
        ORDER BY date_epoch_day DESC, time_second_of_day DESC, id DESC
        """,
    )
    fun observeBetweenDays(startEpochDay: Long, endEpochDay: Long): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE status != 'dismissed'
          AND transfer_account_id IS NULL
          AND (status = 'needs_review' OR category_id IS NULL)
        """,
    )
    fun observeNeedsReviewCount(): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE status != 'dismissed'
          AND transfer_account_id IS NULL
          AND (status = 'needs_review' OR category_id IS NULL)
          AND date_epoch_day >= :startEpochDay AND date_epoch_day <= :endEpochDay
        """,
    )
    fun observeNeedsReviewCountBetweenDays(
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<Int>

    @Query(
        """
        SELECT COALESCE(SUM(
          CASE WHEN status = 'dismissed' THEN 0
               WHEN is_refund = 1 THEN -amount_milli_jod
               ELSE amount_milli_jod END
        ), 0)
        FROM transactions
        WHERE category_id = :categoryId
          AND date_epoch_day >= :startEpochDay AND date_epoch_day <= :endEpochDay
        """,
    )
    suspend fun sumSignedMilliJodForCategoryInRange(
        categoryId: Long,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Long?

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    /**
     * Number of distinct **category names** (across all cycles) that have ever been assigned to
     * transactions whose normalized merchant token is [token]. Used to detect ambiguous merchants:
     * when this returns >1 the rule should not auto-categorize and the row goes to needs-review.
     */
    @Query(
        """
        SELECT COUNT(DISTINCT c.name) FROM transactions t
        INNER JOIN categories c ON c.id = t.category_id
        WHERE t.normalized_merchant_token = :token
          AND t.status != 'dismissed'
          AND t.category_id IS NOT NULL
        """,
    )
    suspend fun distinctCategoryNamesForToken(token: String): Int

    @Update
    suspend fun update(entity: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM transactions WHERE dedup_hash = :hash LIMIT 1")
    suspend fun findByDedupHash(hash: String): TransactionEntity?

    @Query(
        """
        UPDATE transactions SET category_id = :catId, updated_at_epoch_millis = :now
        WHERE normalized_merchant_token = :token AND category_id IS NULL
          AND date_epoch_day >= :startDay AND date_epoch_day <= :endDay
        """,
    )
    suspend fun backApplyCategoryForToken(
        token: String,
        catId: Long,
        startDay: Long,
        endDay: Long,
        now: Long,
    ): Int

    @Query(
        """
        UPDATE transactions SET category_id = NULL, updated_at_epoch_millis = :now
        WHERE category_id = :categoryId
        """,
    )
    suspend fun clearCategoryAssignments(categoryId: Long, now: Long): Int

    /** Count of category_id IS NULL rows in the startDay..endDay range that share the given token. */
    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE normalized_merchant_token = :token AND category_id IS NULL
          AND date_epoch_day >= :startDay AND date_epoch_day <= :endDay
        """,
    )
    suspend fun countBackApplyCategoryCandidatesForToken(
        token: String,
        startDay: Long,
        endDay: Long,
    ): Int

    @Query(
        """
        UPDATE transactions SET category_id = :newId, updated_at_epoch_millis = :now
        WHERE category_id = :oldId
          AND date_epoch_day >= :startEpochDay AND date_epoch_day <= :endEpochDay
        """,
    )
    suspend fun relinkCategoryInRange(
        oldId: Long,
        newId: Long,
        startEpochDay: Long,
        endEpochDay: Long,
        now: Long,
    ): Int

    @Query(
        """
        UPDATE transactions SET account_id = :accountId, updated_at_epoch_millis = :now
        WHERE card_last4 = :identifier AND account_id IS NULL
          AND date_epoch_day >= :startDay AND date_epoch_day <= :endDay
        """,
    )
    suspend fun backApplyAccountForIdentifier(
        identifier: String,
        accountId: Long,
        startDay: Long,
        endDay: Long,
        now: Long,
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE card_last4 = :identifier AND account_id IS NULL
          AND date_epoch_day >= :startDay AND date_epoch_day <= :endDay
        """,
    )
    suspend fun countBackApplyCandidatesForIdentifier(
        identifier: String,
        startDay: Long,
        endDay: Long,
    ): Int

    @Query(
        """
        SELECT COALESCE(SUM(
          CASE WHEN status = 'dismissed' THEN 0
               WHEN is_refund = 1 THEN -amount_milli_jod
               ELSE amount_milli_jod END
        ), 0)
        FROM transactions
        WHERE account_id = :accountId
          AND date_epoch_day >= :startDay AND date_epoch_day <= :endDay
        """,
    )
    suspend fun sumSpendForAccountInRange(
        accountId: Long,
        startDay: Long,
        endDay: Long,
    ): Long?

    @Query(
        """
        SELECT * FROM transactions
        WHERE account_id = :accountId
          AND date_epoch_day >= :startDay AND date_epoch_day <= :endDay
          AND status != 'dismissed'
        ORDER BY date_epoch_day DESC, time_second_of_day DESC, id DESC
        """,
    )
    fun observeTransactionsForAccount(
        accountId: Long,
        startDay: Long,
        endDay: Long,
    ): Flow<List<TransactionEntity>>

    /**
     * 4-digit identifiers that have appeared in ingested SMS but aren't yet mapped to any
     * account. Ordered by frequency (most-seen first) so the edit screen can surface the most
     * relevant suggestions. Empty list when nothing's been ingested.
     */
    @Query(
        """
        SELECT card_last4 FROM transactions
        WHERE card_last4 IS NOT NULL AND card_last4 != ''
          AND card_last4 NOT IN (SELECT identifier FROM account_identifiers)
        GROUP BY card_last4
        ORDER BY COUNT(*) DESC, MAX(date_epoch_day) DESC
        LIMIT 10
        """,
    )
    fun observeUnmappedSmsIdentifiers(): Flow<List<String>>

    /**
     * Most-recent non-dismissed account assigned to a transaction with the same merchant
     * token. Used as a soft fallback when the SMS identifier isn't mapped yet — if the user
     * has previously seen this merchant on a known account, attribute the new row there too.
     */
    @Query(
        """
        SELECT account_id FROM transactions
        WHERE normalized_merchant_token = :token
          AND account_id IS NOT NULL
          AND status != 'dismissed'
        ORDER BY date_epoch_day DESC, time_second_of_day DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun getLatestAccountIdForMerchantToken(token: String): Long?

    @Query(
        """
        UPDATE transactions SET status = 'needs_review', updated_at_epoch_millis = :now
        WHERE account_id IS NULL AND status != 'dismissed'
        """,
    )
    suspend fun markNullAccountAsNeedsReview(now: Long): Int

    @Query("SELECT * FROM transactions WHERE status = 'needs_review'")
    suspend fun getNeedsReview(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE normalized_merchant_token = :token")
    suspend fun getAllByMerchantToken(token: String): List<TransactionEntity>

    @Query(
        """
        UPDATE transactions SET account_id = NULL, updated_at_epoch_millis = :now
        WHERE account_id = :accountId
        """,
    )
    suspend fun clearAccountAssignments(accountId: Long, now: Long): Int

    @Query(
        """
        UPDATE transactions SET transfer_account_id = NULL, updated_at_epoch_millis = :now
        WHERE transfer_account_id = :accountId
        """,
    )
    suspend fun clearTransferDestinations(accountId: Long, now: Long): Int
}
