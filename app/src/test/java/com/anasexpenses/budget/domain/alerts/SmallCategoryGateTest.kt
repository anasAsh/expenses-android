package com.anasexpenses.budget.domain.alerts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * PRD §4.7 — suppress push when monthly target is < 30 JOD OR < 5% of total budget.
 * Targets ≤ 0 are always suppressed. Zero/negative totals fall back to the absolute floor.
 */
@RunWith(JUnit4::class)
class SmallCategoryGateTest {

    @Test
    fun shouldSuppressPush_zeroTarget_returnsTrue() {
        assertTrue(SmallCategoryGate.shouldSuppressPush(0L, 1_000_000L))
    }

    @Test
    fun shouldSuppressPush_negativeTarget_returnsTrue() {
        assertTrue(SmallCategoryGate.shouldSuppressPush(-1L, 1_000_000L))
    }

    @Test
    fun shouldSuppressPush_targetBelowThirtyJod_returnsTrue() {
        // 29.999 JOD → still below the 30 JOD absolute floor.
        assertTrue(SmallCategoryGate.shouldSuppressPush(29_999L, 1_000_000L))
    }

    @Test
    fun shouldSuppressPush_targetAtThirtyJod_andSignificantShareOfTotal_returnsFalse() {
        // 30 JOD target out of 100 JOD total → 30% of budget → not gated.
        assertFalse(SmallCategoryGate.shouldSuppressPush(30_000L, 100_000L))
    }

    @Test
    fun shouldSuppressPush_targetIsLessThanFivePercentOfTotal_returnsTrue() {
        // 40 JOD target out of 10000 JOD total → 0.4% → gated despite being ≥ 30 JOD.
        assertTrue(SmallCategoryGate.shouldSuppressPush(40_000L, 10_000_000L))
    }

    @Test
    fun shouldSuppressPush_targetExactlyFivePercentOfTotal_returnsFalse() {
        // 50/1000 = 5% exactly → not below threshold.
        assertFalse(SmallCategoryGate.shouldSuppressPush(50_000L, 1_000_000L))
    }

    @Test
    fun shouldSuppressPush_zeroTotalBudget_passesThroughAbsoluteFloorOnly() {
        // Without a meaningful total to compare against, only the 30 JOD floor applies.
        assertFalse(SmallCategoryGate.shouldSuppressPush(50_000L, 0L))
    }
}
