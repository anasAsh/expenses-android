package com.anasexpenses.budget.domain.account

import org.junit.Assert.assertEquals
import org.junit.Test

class AccountBalanceTest {

    @Test
    fun netOutflow_subtractsIncomingFromSpend() {
        assertEquals(150_000L, AccountBalance.netOutflowMilliJod(spendMilliJod = 200_000L, incomingTransfersMilliJod = 50_000L))
    }

    @Test
    fun netOutflow_canGoNegativeWhenIncomingExceedsSpend() {
        assertEquals(-30_000L, AccountBalance.netOutflowMilliJod(spendMilliJod = 20_000L, incomingTransfersMilliJod = 50_000L))
    }

    @Test
    fun runningBalance_applyOpeningSpendAndIncoming() {
        val running = AccountBalance.runningBalanceMilliJod(
            openingBalanceMilliJod = 1_000_000L,
            spendMilliJod = 250_000L,
            incomingTransfersMilliJod = 400_000L,
        )
        assertEquals(1_150_000L, running)
    }

    @Test
    fun runningBalance_zeroOpeningStillReturnsSomethingMeaningful() {
        // Cash account: opening 0, no outgoing, 400 came in from bank withdrawal.
        val running = AccountBalance.runningBalanceMilliJod(
            openingBalanceMilliJod = 0L,
            spendMilliJod = 0L,
            incomingTransfersMilliJod = 400_000L,
        )
        assertEquals(400_000L, running)
    }
}
