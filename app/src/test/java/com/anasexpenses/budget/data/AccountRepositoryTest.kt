package com.anasexpenses.budget.data

import com.anasexpenses.budget.data.local.entity.AccountKind
import com.anasexpenses.budget.data.local.entity.TxStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for [AccountRepository] backed by an in-memory Room DB (see [BaseRepoTest]).
 *
 * Each test seeds state directly through DAOs / [Builders] and then exercises the repo,
 * verifying behavior via the DAOs again (round-trip) — no production code is mocked.
 */
class AccountRepositoryTest : BaseRepoTest() {

    private val repo: AccountRepository by lazy {
        AccountRepository(
            accountDao = db.accountDao(),
            accountIdentifierDao = db.accountIdentifierDao(),
            transactionDao = db.transactionDao(),
        )
    }

    // ------------------------------------------------------------------
    // addAccount
    // ------------------------------------------------------------------

    @Test
    fun addAccount_withDefaults_persistsBankKindAndZeroOpeningBalance() = runTest {
        val id = repo.addAccount(name = "Main Checking")

        val saved = db.accountDao().getById(id)
        assertNotNull(saved)
        assertEquals("Main Checking", saved!!.name)
        assertEquals(AccountKind.BANK, saved.kind)
        assertEquals(0L, saved.openingBalanceMilliJod)
    }

    @Test
    fun addAccount_withCardKindAndOpeningBalance_persistsBothFields() = runTest {
        val id = repo.addAccount(
            name = "Travel Card",
            kind = AccountKind.CARD,
            openingBalanceMilliJod = 250_000L,
        )

        val saved = db.accountDao().getById(id)!!
        assertEquals(AccountKind.CARD, saved.kind)
        assertEquals(250_000L, saved.openingBalanceMilliJod)
    }

    @Test
    fun addAccount_trimsWhitespaceFromName() = runTest {
        val id = repo.addAccount(name = "   Spaced   ")
        assertEquals("Spaced", db.accountDao().getById(id)!!.name)
    }

    @Test(expected = IllegalArgumentException::class)
    fun addAccount_withBlankName_throws() = runTest {
        repo.addAccount(name = "   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun addAccount_withEmptyName_throws() = runTest {
        repo.addAccount(name = "")
    }

    // ------------------------------------------------------------------
    // get / observe accounts
    // ------------------------------------------------------------------

    @Test
    fun getAccount_returnsRowWhenPresent() = runTest {
        val id = repo.addAccount(name = "Checking")
        val acc = repo.getAccount(id)
        assertNotNull(acc)
        assertEquals("Checking", acc!!.name)
    }

    @Test
    fun getAccount_returnsNullWhenAbsent() = runTest {
        assertNull(repo.getAccount(9_999L))
    }

    @Test
    fun getAllAccounts_returnsAllInsertedRows() = runTest {
        repo.addAccount(name = "Bravo")
        repo.addAccount(name = "Alpha")
        repo.addAccount(name = "Charlie")

        val names = repo.getAllAccounts().map { it.name }
        // DAO orders alphabetically COLLATE NOCASE ASC.
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), names)
    }

    @Test
    fun observeAccounts_emitsAllPersistedAccounts() = runTest {
        repo.addAccount(name = "Visa")
        repo.addAccount(name = "Cash Wallet", kind = AccountKind.CASH)

        val emitted = repo.observeAccounts().first()
        assertEquals(2, emitted.size)
        assertEquals(setOf("Visa", "Cash Wallet"), emitted.map { it.name }.toSet())
    }

    @Test
    fun firstAccountId_returnsNullWhenNoAccountsExist() = runTest {
        assertNull(repo.firstAccountId())
    }

    @Test
    fun firstAccountId_returnsLowestIdAfterInserts() = runTest {
        val first = repo.addAccount(name = "First")
        repo.addAccount(name = "Second")

        assertEquals(first, repo.firstAccountId())
    }

    // ------------------------------------------------------------------
    // updateAccount
    // ------------------------------------------------------------------

    @Test
    fun updateAccount_roundTripsNameAndOpeningBalance() = runTest {
        val id = repo.addAccount(name = "Original")
        val saved = db.accountDao().getById(id)!!

        repo.updateAccount(saved.copy(name = "Renamed", openingBalanceMilliJod = 75_000L))

        val updated = db.accountDao().getById(id)!!
        assertEquals("Renamed", updated.name)
        assertEquals(75_000L, updated.openingBalanceMilliJod)
    }

    // ------------------------------------------------------------------
    // deleteAccount
    // ------------------------------------------------------------------

    @Test
    fun deleteAccount_clearsReferencingTransactionsAndCascadesIdentifiers() = runTest {
        val accountId = repo.addAccount(name = "ToDelete")
        val otherAccountId = repo.addAccount(name = "Other")
        val idIdentifierRow = db.accountIdentifierDao().insertReplace(
            Builders.accountIdentifier(accountId = accountId, identifier = "9999"),
        )
        val sourceTxId = db.transactionDao().insert(
            Builders.transaction(accountId = accountId, merchant = "MerchA"),
        )
        val transferTxId = db.transactionDao().insert(
            Builders.transaction(
                accountId = otherAccountId,
                transferAccountId = accountId,
                merchant = "MerchB",
                // Distinct dateEpochDay so dedup hash differs.
                dateEpochDay = Builders.DEFAULT_DAY + 1,
            ),
        )

        val removed = repo.deleteAccount(accountId)

        assertEquals(1, removed)
        // account row gone
        assertNull(db.accountDao().getById(accountId))
        // identifier cascade-deleted
        assertNull(db.accountIdentifierDao().getByIdentifier("9999"))
        // We also confirm the identifier row id is no longer addressable via deleteById (0 rows
        // removed) — proves the cascade really fired.
        assertEquals(0, db.accountIdentifierDao().deleteById(idIdentifierRow))
        // transactions retained but account columns cleared.
        val sourceTx = db.transactionDao().getById(sourceTxId)!!
        val transferTx = db.transactionDao().getById(transferTxId)!!
        assertNull(sourceTx.accountId)
        assertNull(transferTx.transferAccountId)
        // sibling fields untouched
        assertEquals(otherAccountId, transferTx.accountId)
    }

    @Test
    fun deleteAccount_withUnknownId_returnsZero() = runTest {
        assertEquals(0, repo.deleteAccount(12_345L))
    }

    // ------------------------------------------------------------------
    // mapIdentifier
    // ------------------------------------------------------------------

    @Test
    fun mapIdentifier_withFourDigits_persistsMapping() = runTest {
        val accountId = repo.addAccount(name = "Card A")

        repo.mapIdentifier("4321", accountId)

        val resolved = db.accountIdentifierDao().getByIdentifier("4321")
        assertNotNull(resolved)
        assertEquals(accountId, resolved!!.accountId)
    }

    @Test
    fun mapIdentifier_calledTwiceWithSameIdentifier_replacesAccountAssignment() = runTest {
        val firstAccount = repo.addAccount(name = "Old Card")
        val secondAccount = repo.addAccount(name = "New Card")

        repo.mapIdentifier("1234", firstAccount)
        repo.mapIdentifier("1234", secondAccount)

        val all = repo.observeAllIdentifiers().first().filter { it.identifier == "1234" }
        assertEquals(1, all.size)
        assertEquals(secondAccount, all.single().accountId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun mapIdentifier_withThreeDigits_throws() = runTest {
        val accountId = repo.addAccount(name = "Card")
        repo.mapIdentifier("123", accountId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun mapIdentifier_withLetters_throws() = runTest {
        val accountId = repo.addAccount(name = "Card")
        repo.mapIdentifier("12a4", accountId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun mapIdentifier_withEmptyString_throws() = runTest {
        val accountId = repo.addAccount(name = "Card")
        repo.mapIdentifier("", accountId)
    }

    // ------------------------------------------------------------------
    // deleteIdentifier
    // ------------------------------------------------------------------

    @Test
    fun deleteIdentifier_removesRowAndReturnsCount() = runTest {
        val accountId = repo.addAccount(name = "Card")
        val rowId = db.accountIdentifierDao().insertReplace(
            Builders.accountIdentifier(accountId = accountId, identifier = "5555"),
        )

        assertEquals(1, repo.deleteIdentifier(rowId))
        assertEquals(0, repo.deleteIdentifier(rowId))
        assertNull(db.accountIdentifierDao().getByIdentifier("5555"))
    }

    // ------------------------------------------------------------------
    // resolveAccountForIdentifier
    // ------------------------------------------------------------------

    @Test
    fun resolveAccountForIdentifier_withNull_returnsNull() = runTest {
        assertNull(repo.resolveAccountForIdentifier(null))
    }

    @Test
    fun resolveAccountForIdentifier_withEmpty_returnsNull() = runTest {
        assertNull(repo.resolveAccountForIdentifier(""))
    }

    @Test
    fun resolveAccountForIdentifier_withUnknown_returnsNull() = runTest {
        assertNull(repo.resolveAccountForIdentifier("0000"))
    }

    @Test
    fun resolveAccountForIdentifier_withKnown_returnsAccountId() = runTest {
        val accountId = repo.addAccount(name = "Card")
        repo.mapIdentifier("7777", accountId)

        assertEquals(accountId, repo.resolveAccountForIdentifier("7777"))
    }

    // ------------------------------------------------------------------
    // countBackApplyCandidates
    // ------------------------------------------------------------------

    @Test
    fun countBackApplyCandidates_countsOnlyNullAccountRowsMatchingIdentifierInRange() = runTest {
        val accountId = repo.addAccount(name = "Card")
        val cycleStart = Builders.DEFAULT_DAY - 2
        val cycleEnd = Builders.DEFAULT_DAY + 2

        // In range, account_id IS NULL, identifier match → counted.
        db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "1234",
                accountId = null,
                merchant = "M1",
                dateEpochDay = Builders.DEFAULT_DAY,
            ),
        )
        // In range, identifier match, but account already assigned → NOT counted.
        db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "1234",
                accountId = accountId,
                merchant = "M2",
                dateEpochDay = Builders.DEFAULT_DAY + 1,
            ),
        )
        // In range, account null, but identifier mismatch → NOT counted.
        db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "9999",
                accountId = null,
                merchant = "M3",
                dateEpochDay = Builders.DEFAULT_DAY,
                timeSecondOfDay = Builders.DEFAULT_TIME_SECOND + 1,
            ),
        )
        // Outside range → NOT counted.
        db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "1234",
                accountId = null,
                merchant = "M4",
                dateEpochDay = cycleEnd + 5,
            ),
        )

        val count = repo.countBackApplyCandidates(
            identifier = "1234",
            startDay = cycleStart,
            endDay = cycleEnd,
        )
        assertEquals(1, count)
    }

    // ------------------------------------------------------------------
    // backApplyAccountForIdentifier
    // ------------------------------------------------------------------

    @Test
    fun backApplyAccountForIdentifier_updatesOnlyInRangeAndUnassigned() = runTest {
        val accountId = repo.addAccount(name = "Card")
        val cycleStart = Builders.DEFAULT_DAY - 2
        val cycleEnd = Builders.DEFAULT_DAY + 2

        // Two in-range candidates.
        val inA = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "4242",
                accountId = null,
                merchant = "InA",
                dateEpochDay = Builders.DEFAULT_DAY,
            ),
        )
        val inB = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "4242",
                accountId = null,
                merchant = "InB",
                dateEpochDay = Builders.DEFAULT_DAY + 1,
            ),
        )
        // One outside range.
        val outside = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "4242",
                accountId = null,
                merchant = "Out",
                dateEpochDay = cycleEnd + 10,
            ),
        )
        // One already assigned (different identifier or assigned).
        val assigned = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "4242",
                accountId = accountId,
                merchant = "Assigned",
                dateEpochDay = Builders.DEFAULT_DAY,
                timeSecondOfDay = Builders.DEFAULT_TIME_SECOND + 1,
            ),
        )

        val updated = repo.backApplyAccountForIdentifier(
            identifier = "4242",
            accountId = accountId,
            startDay = cycleStart,
            endDay = cycleEnd,
        )

        assertEquals(2, updated)
        assertEquals(accountId, db.transactionDao().getById(inA)!!.accountId)
        assertEquals(accountId, db.transactionDao().getById(inB)!!.accountId)
        // Outside-range stays null.
        assertNull(db.transactionDao().getById(outside)!!.accountId)
        // Pre-assigned stays as-is.
        assertEquals(accountId, db.transactionDao().getById(assigned)!!.accountId)
    }

    // ------------------------------------------------------------------
    // sumSpendForAccount
    // ------------------------------------------------------------------

    @Test
    fun sumSpendForAccount_addsCharges_subtractsRefunds_ignoresDismissed() = runTest {
        val accountId = repo.addAccount(name = "Card")
        val cycleStart = Builders.DEFAULT_DAY - 2
        val cycleEnd = Builders.DEFAULT_DAY + 2

        // +5000 normal charge
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 5_000L,
                accountId = accountId,
                merchant = "A",
                dateEpochDay = Builders.DEFAULT_DAY,
            ),
        )
        // +3000 refund → subtracts
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 3_000L,
                isRefund = true,
                accountId = accountId,
                merchant = "B",
                dateEpochDay = Builders.DEFAULT_DAY + 1,
            ),
        )
        // Dismissed → contributes 0
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 9_000L,
                status = TxStatus.DISMISSED,
                accountId = accountId,
                merchant = "C",
                dateEpochDay = Builders.DEFAULT_DAY + 2,
            ),
        )

        val sum = repo.sumSpendForAccount(accountId, cycleStart, cycleEnd)
        assertEquals(2_000L, sum)
    }

    @Test
    fun sumSpendForAccount_withNoRows_returnsZero() = runTest {
        val accountId = repo.addAccount(name = "Empty Card")
        val sum = repo.sumSpendForAccount(accountId, 0L, Long.MAX_VALUE)
        assertEquals(0L, sum)
    }

    // ------------------------------------------------------------------
    // sumIncomingTransfers
    // ------------------------------------------------------------------

    @Test
    fun sumIncomingTransfers_sumsOnlyNonRefundNonDismissedTransferDestinations() = runTest {
        val destAccount = repo.addAccount(name = "Cash")
        val sourceAccount = repo.addAccount(name = "Bank")
        val cycleStart = Builders.DEFAULT_DAY - 2
        val cycleEnd = Builders.DEFAULT_DAY + 5

        // Counted: 4000
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 4_000L,
                accountId = sourceAccount,
                transferAccountId = destAccount,
                merchant = "T1",
                dateEpochDay = Builders.DEFAULT_DAY,
            ),
        )
        // Counted: 2500
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 2_500L,
                accountId = sourceAccount,
                transferAccountId = destAccount,
                merchant = "T2",
                dateEpochDay = Builders.DEFAULT_DAY + 1,
            ),
        )
        // Refund — excluded.
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 1_000L,
                isRefund = true,
                accountId = sourceAccount,
                transferAccountId = destAccount,
                merchant = "T3",
                dateEpochDay = Builders.DEFAULT_DAY + 2,
            ),
        )
        // Dismissed — excluded.
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 5_000L,
                status = TxStatus.DISMISSED,
                accountId = sourceAccount,
                transferAccountId = destAccount,
                merchant = "T4",
                dateEpochDay = Builders.DEFAULT_DAY + 3,
            ),
        )
        // Out of range — excluded.
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 10_000L,
                accountId = sourceAccount,
                transferAccountId = destAccount,
                merchant = "T5",
                dateEpochDay = cycleEnd + 100,
            ),
        )

        val sum = repo.sumIncomingTransfers(destAccount, cycleStart, cycleEnd)
        assertEquals(6_500L, sum)
    }

    // ------------------------------------------------------------------
    // identifier Flow observers
    // ------------------------------------------------------------------

    @Test
    fun observeIdentifiersForAccount_emitsOnlyMatchingAccount() = runTest {
        val first = repo.addAccount(name = "First")
        val second = repo.addAccount(name = "Second")
        repo.mapIdentifier("1111", first)
        repo.mapIdentifier("2222", first)
        repo.mapIdentifier("3333", second)

        val firstRows = repo.observeIdentifiersForAccount(first).first()
        val secondRows = repo.observeIdentifiersForAccount(second).first()

        assertEquals(setOf("1111", "2222"), firstRows.map { it.identifier }.toSet())
        assertTrue(firstRows.all { it.accountId == first })
        assertEquals(listOf("3333"), secondRows.map { it.identifier })
    }

    @Test
    fun observeAllIdentifiers_emitsEveryRowAcrossAccounts() = runTest {
        val a = repo.addAccount(name = "Acc A")
        val b = repo.addAccount(name = "Acc B")
        repo.mapIdentifier("1010", a)
        repo.mapIdentifier("2020", b)
        repo.mapIdentifier("3030", b)

        val all = repo.observeAllIdentifiers().first()
        assertEquals(3, all.size)
        assertEquals(setOf("1010", "2020", "3030"), all.map { it.identifier }.toSet())
    }
}
