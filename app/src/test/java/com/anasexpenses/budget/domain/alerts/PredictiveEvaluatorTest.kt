package com.anasexpenses.budget.domain.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveEvaluatorTest {
    @Test
    fun projected_linearInterpolation_midMonth() {
        val projected = PredictiveEvaluator.projectedMonthEndSpend(
            currentSpendMilli = 1000L * 1000L,
            dayOfMonth = 15,
            daysInMonth = 30,
        )
        assertEquals(2000L * 1000L, projected)
    }

    @Test
    fun predictive110_vs_target() {
        assertTrue(
            PredictiveEvaluator.exceedsPredictiveThreshold(
                projectedMilli = 1100,
                targetMilli = 1000,
            ),
        )
        assertFalse(
            PredictiveEvaluator.exceedsPredictiveThreshold(
                projectedMilli = 1099,
                targetMilli = 1000,
            ),
        )
    }

    @Test
    fun projected_zeroDayOfMonth_returnsCurrentSpendUnchanged() {
        // Guard against div-by-zero on the very first day before cycle start lands in range.
        assertEquals(
            500_000L,
            PredictiveEvaluator.projectedMonthEndSpend(
                currentSpendMilli = 500_000L,
                dayOfMonth = 0,
                daysInMonth = 30,
            ),
        )
    }

    @Test
    fun projected_zeroDaysInMonth_returnsCurrentSpendUnchanged() {
        assertEquals(
            500_000L,
            PredictiveEvaluator.projectedMonthEndSpend(
                currentSpendMilli = 500_000L,
                dayOfMonth = 15,
                daysInMonth = 0,
            ),
        )
    }

    @Test
    fun projected_endOfCycle_equalsCurrentSpend() {
        // Day == daysInMonth: linear projection just returns current spend.
        assertEquals(
            750_000L,
            PredictiveEvaluator.projectedMonthEndSpend(
                currentSpendMilli = 750_000L,
                dayOfMonth = 30,
                daysInMonth = 30,
            ),
        )
    }

    @Test
    fun predictive_exactlyAtTarget_doesNotExceed() {
        // 100% projection vs target → still below 110% trigger.
        assertFalse(
            PredictiveEvaluator.exceedsPredictiveThreshold(
                projectedMilli = 1000L,
                targetMilli = 1000L,
            ),
        )
    }

    @Test
    fun predictive_zeroTarget_returnsFalse() {
        // Avoid pathological divide-by-zero alerts when target isn't configured yet.
        assertFalse(
            PredictiveEvaluator.exceedsPredictiveThreshold(
                projectedMilli = 9_999_999L,
                targetMilli = 0L,
            ),
        )
    }

    @Test
    fun predictive_negativeTarget_returnsFalse() {
        assertFalse(
            PredictiveEvaluator.exceedsPredictiveThreshold(
                projectedMilli = 1L,
                targetMilli = -10L,
            ),
        )
    }

    @Test
    fun predictive_projectedFarOverTarget_returnsTrue() {
        assertTrue(
            PredictiveEvaluator.exceedsPredictiveThreshold(
                projectedMilli = 10_000L,
                targetMilli = 1_000L,
            ),
        )
    }
}
