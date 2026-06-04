package com.anasexpenses.budget.domain.budget

import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxSource
import com.anasexpenses.budget.data.local.entity.TxStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Unit coverage for [BudgetRollup.signedAmountMilliJod]: dismissed rows contribute 0, refunds
 * negate, everything else is positive (PRD §4.1 / §5).
 */
@RunWith(JUnit4::class)
class BudgetRollupTest {

    private fun tx(
        amount: Long = 10_000L,
        status: String = TxStatus.AUTO,
        isRefund: Boolean = false,
    ): TransactionEntity = TransactionEntity(
        id = 0,
        amountMilliJod = amount,
        currency = "JOD",
        merchant = "Carrefour",
        normalizedMerchant = "carrefour",
        normalizedMerchantToken = "carrefour",
        categoryId = null,
        dateEpochDay = 20_000L,
        timeSecondOfDay = 0,
        source = TxSource.SMS,
        confidence = 0.95f,
        status = status,
        isRefund = isRefund,
        rawSms = null,
        cardLast4 = null,
        dedupHash = null,
        bankTemplateId = null,
        accountId = null,
        transferAccountId = null,
        createdAtEpochMillis = 0L,
        updatedAtEpochMillis = 0L,
    )

    @Test
    fun signedAmountMilliJod_normalTransaction_returnsPositiveAmount() {
        assertEquals(10_000L, BudgetRollup.signedAmountMilliJod(tx(amount = 10_000L)))
    }

    @Test
    fun signedAmountMilliJod_refund_returnsNegativeAmount() {
        assertEquals(-7_500L, BudgetRollup.signedAmountMilliJod(tx(amount = 7_500L, isRefund = true)))
    }

    @Test
    fun signedAmountMilliJod_dismissed_returnsZero() {
        assertEquals(0L, BudgetRollup.signedAmountMilliJod(tx(status = TxStatus.DISMISSED)))
    }

    @Test
    fun signedAmountMilliJod_dismissedRefund_returnsZeroNotNegative() {
        // Dismissed wins over refund: dismissed rows always contribute 0.
        assertEquals(
            0L,
            BudgetRollup.signedAmountMilliJod(
                tx(amount = 12_000L, status = TxStatus.DISMISSED, isRefund = true),
            ),
        )
    }

    @Test
    fun signedAmountMilliJod_needsReview_stillCountsAsSpend() {
        assertEquals(
            5_500L,
            BudgetRollup.signedAmountMilliJod(tx(amount = 5_500L, status = TxStatus.NEEDS_REVIEW)),
        )
    }
}
