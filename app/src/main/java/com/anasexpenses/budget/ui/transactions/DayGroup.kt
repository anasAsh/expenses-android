package com.anasexpenses.budget.ui.transactions

import com.anasexpenses.budget.data.local.entity.TransactionEntity
import java.time.LocalDate

/**
 * Pure helper that groups transactions by their epoch-day. Output is ordered
 * descending (newest day first); within each day the input order is preserved.
 */
internal fun groupByDay(
    transactions: List<TransactionEntity>,
): List<Pair<LocalDate, List<TransactionEntity>>> =
    transactions
        .groupBy { LocalDate.ofEpochDay(it.dateEpochDay) }
        .toSortedMap(reverseOrder())
        .map { (day, txns) -> day to txns }
