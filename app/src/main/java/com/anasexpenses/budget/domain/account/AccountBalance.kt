package com.anasexpenses.budget.domain.account

/**
 * Pure helper for computing per-account roll-ups. No Android imports so it stays unit-testable.
 *
 * The repository emits raw sums from SQL queries (spend on the source side, incoming transfers
 * on the destination side). This object turns those into the numbers the UI shows.
 */
object AccountBalance {

    /**
     * Net effect on the account in the cycle: outgoing spend minus incoming transfers. Both
     * inputs come from milli-JOD SQL `SUM(...)` queries; refunds are already negated upstream.
     */
    fun netOutflowMilliJod(spendMilliJod: Long, incomingTransfersMilliJod: Long): Long =
        spendMilliJod - incomingTransfersMilliJod

    /**
     * Running balance = opening + incoming transfers − outgoing spend. When the user hasn't set
     * an opening balance ([openingBalanceMilliJod] is 0) this still gives a sensible "money
     * arrived minus money left" figure, but the UI suppresses the line in that case.
     */
    fun runningBalanceMilliJod(
        openingBalanceMilliJod: Long,
        spendMilliJod: Long,
        incomingTransfersMilliJod: Long,
    ): Long = openingBalanceMilliJod - spendMilliJod + incomingTransfersMilliJod
}
