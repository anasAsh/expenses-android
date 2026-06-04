package com.anasexpenses.budget.domain.dedup

import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxSource
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.domain.PrdConstants
import com.anasexpenses.budget.domain.time.epochMillisFrom
import java.time.ZoneId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Branch-coverage for [DedupMatcher.isDuplicate]: card-match table (null/null, null/value,
 * value/value), merchant similarity gate, and the ±5min epoch-millis window
 * (PRD §4.2.2). Time is computed in a fixed UTC zone so tests are machine-independent.
 */
@RunWith(JUnit4::class)
class DedupMatcherTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val baseDay = 20_000L
    private val baseSecond = 12 * 3600
    private val baseInstantMillis = epochMillisFrom(baseDay, baseSecond, zone)

    private fun existing(
        cardLast4: String? = "1234",
        normalizedMerchant: String = "carrefour",
        dateEpochDay: Long = baseDay,
        timeSecondOfDay: Int = baseSecond,
    ): TransactionEntity = TransactionEntity(
        id = 1L,
        amountMilliJod = 10_000L,
        currency = "JOD",
        merchant = normalizedMerchant,
        normalizedMerchant = normalizedMerchant,
        normalizedMerchantToken = normalizedMerchant,
        categoryId = null,
        dateEpochDay = dateEpochDay,
        timeSecondOfDay = timeSecondOfDay,
        source = TxSource.SMS,
        confidence = 0.95f,
        status = TxStatus.AUTO,
        isRefund = false,
        rawSms = null,
        cardLast4 = cardLast4,
        dedupHash = null,
        bankTemplateId = null,
        accountId = null,
        transferAccountId = null,
        createdAtEpochMillis = 0L,
        updatedAtEpochMillis = 0L,
    )

    @Test
    fun isDuplicate_sameCardSameMerchantSameTime_returnsTrue() {
        assertTrue(
            DedupMatcher.isDuplicate(
                cardLast4 = "1234",
                normalizedMerchant = "carrefour",
                instantMillis = baseInstantMillis,
                existing = existing(),
                zone = zone,
            ),
        )
    }

    @Test
    fun isDuplicate_differentCard_returnsFalse() {
        assertFalse(
            DedupMatcher.isDuplicate(
                cardLast4 = "9999",
                normalizedMerchant = "carrefour",
                instantMillis = baseInstantMillis,
                existing = existing(cardLast4 = "1234"),
                zone = zone,
            ),
        )
    }

    @Test
    fun isDuplicate_existingHasNullCardCandidateHasCard_returnsFalse() {
        // Card mismatch via null/value asymmetry.
        assertFalse(
            DedupMatcher.isDuplicate(
                cardLast4 = "1234",
                normalizedMerchant = "carrefour",
                instantMillis = baseInstantMillis,
                existing = existing(cardLast4 = null),
                zone = zone,
            ),
        )
    }

    @Test
    fun isDuplicate_bothCardsEmpty_treatedAsMatch_andPassesWhenMerchantAndTimeMatch() {
        // candidate "" + existing null → both null/empty → cardsMatch returns true.
        assertTrue(
            DedupMatcher.isDuplicate(
                cardLast4 = "",
                normalizedMerchant = "carrefour",
                instantMillis = baseInstantMillis,
                existing = existing(cardLast4 = null),
                zone = zone,
            ),
        )
    }

    @Test
    fun isDuplicate_differentMerchant_returnsFalse() {
        assertFalse(
            DedupMatcher.isDuplicate(
                cardLast4 = "1234",
                normalizedMerchant = "starbucks coffee",
                instantMillis = baseInstantMillis,
                existing = existing(normalizedMerchant = "carrefour"),
                zone = zone,
            ),
        )
    }

    @Test
    fun isDuplicate_withinFiveMinuteWindow_returnsTrue() {
        // 4 min 59 sec later — still within DEDUP_WINDOW_MS.
        val withinMs = baseInstantMillis + (PrdConstants.DEDUP_WINDOW_MS - 1_000L)
        assertTrue(
            DedupMatcher.isDuplicate(
                cardLast4 = "1234",
                normalizedMerchant = "carrefour",
                instantMillis = withinMs,
                existing = existing(),
                zone = zone,
            ),
        )
    }

    @Test
    fun isDuplicate_atExactBoundary_returnsTrue() {
        val boundary = baseInstantMillis + PrdConstants.DEDUP_WINDOW_MS
        assertTrue(
            DedupMatcher.isDuplicate(
                cardLast4 = "1234",
                normalizedMerchant = "carrefour",
                instantMillis = boundary,
                existing = existing(),
                zone = zone,
            ),
        )
    }

    @Test
    fun isDuplicate_outsideFiveMinuteWindow_returnsFalse() {
        val outsideMs = baseInstantMillis + PrdConstants.DEDUP_WINDOW_MS + 1L
        assertFalse(
            DedupMatcher.isDuplicate(
                cardLast4 = "1234",
                normalizedMerchant = "carrefour",
                instantMillis = outsideMs,
                existing = existing(),
                zone = zone,
            ),
        )
    }
}
