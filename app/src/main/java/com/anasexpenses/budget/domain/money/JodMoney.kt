package com.anasexpenses.budget.domain.money

import java.math.BigDecimal
import java.math.RoundingMode

/** Store amounts as thousandths of JOD (3 decimal places). */
object JodMoney {
    /** Largest single amount accepted from user input (1,000,000 JOD); guards against typos. */
    const val MAX_ENTRY_MILLI_JOD = 1_000_000_000L

    fun parseToMilliJod(amountText: String): Long {
        val bd = BigDecimal(amountText.trim()).setScale(3, RoundingMode.UNNECESSARY)
        return bd.multiply(BigDecimal(1000)).longValueExact()
    }
}
