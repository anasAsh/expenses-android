package com.anasexpenses.budget.data

import com.anasexpenses.budget.data.local.entity.RuleSource
import com.anasexpenses.budget.data.local.entity.TxSource
import com.anasexpenses.budget.data.local.entity.TxStatus
import io.mockk.coVerify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [TransactionRepository]. Inherits the Room/Robolectric scaffolding from
 * [BaseRepoTest] and reuses [Builders] to keep fixtures terse. [UserPreferencesRepository]
 * is mocked per-test with [io.mockk.mockk] — we only stub the one flow the repo reads
 * (`defaultCashAccountId`), so a small helper centralises that.
 */
class TransactionRepositoryTest : BaseRepoTest() {

    /** Accounts are on by default here so the account-routing tests keep covering that mode. */
    private fun repo(accountsEnabled: Boolean = true): TransactionRepository =
        TransactionRepository(
            transactionDao = db.transactionDao(),
            cycleDao = db.cycleDao(),
            categoryDao = db.categoryDao(),
            ruleDao = db.ruleDao(),
            bankTemplateDao = db.bankTemplateDao(),
            accountDao = db.accountDao(),
            accountIdentifierDao = db.accountIdentifierDao(),
            alertCoordinator = alertCoordinator,
            appMetricsRepository = metrics,
        ).also { it.accountsEnabled = accountsEnabled }

    /** April 4, 2026 covers the SMS date in fixtures. */
    private suspend fun aprilCycleId(): Long = db.cycleDao().insert(
        Builders.cycle(
            startEpochDay = Builders.epochDay(2026, 3, 20),
            endEpochDay = Builders.epochDay(2026, 4, 30),
        ),
    )

    private suspend fun rowsInAprilCycle(): List<com.anasexpenses.budget.data.local.entity.TransactionEntity> =
        db.transactionDao()
            .observeBetweenDays(Builders.epochDay(2026, 3, 20), Builders.epochDay(2026, 4, 30))
            .first()

    // -------------------------------------------------------------------------------------
    // ingestSmsBodies — happy paths
    // -------------------------------------------------------------------------------------

    @Test
    fun ingestSmsBodies_englishCardSms_insertsOneRowNeedsReviewWhenIdentifierUnmapped() = runTest {
        aprilCycleId()
        val r = repo()

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from Talabat for JOD 12.410 on 04-Apr-2026 at 13:52"),
        )

        val rows = rowsInAprilCycle()
        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals("Talabat", row.merchant)
        assertEquals(12_410L, row.amountMilliJod)
        assertEquals("1234", row.cardLast4)
        assertEquals("JOD", row.currency)
        // No account_identifiers mapping AND no merchant history → identifierUnmapped → needs_review.
        assertNull(row.accountId)
        assertEquals(TxStatus.NEEDS_REVIEW, row.status)
        assertEquals(TxSource.SMS, row.source)
    }

    @Test
    fun ingestSmsBodies_englishCardSms_identifierMapped_routesToAccountAndAutoStatus() = runTest {
        aprilCycleId()
        val accId = db.accountDao().insert(Builders.account(name = "Visa"))
        db.accountIdentifierDao().insertReplace(Builders.accountIdentifier(accountId = accId, identifier = "1234"))
        val r = repo()

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from Talabat for JOD 12.410 on 04-Apr-2026 at 13:52"),
        )

        val row = rowsInAprilCycle().single()
        assertEquals(accId, row.accountId)
        // English card SMS reports confidence 0.95 (>= 0.85 CONFIDENCE_AUTO_MIN) and identifier is mapped.
        assertEquals(TxStatus.AUTO, row.status)
    }

    @Test
    fun ingestSmsBodies_arabicClickSms_identifierMapped_isNeedsReviewDueToLowConfidence() = runTest {
        // Arab Click SMS dates default to LocalDate.now(); use a wide cycle covering today (2026-06-04).
        db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = Builders.epochDay(2025, 1, 1),
                endEpochDay = Builders.epochDay(2027, 12, 31),
            ),
        )
        val bankId = db.accountDao().insert(Builders.account(name = "Bank"))
        db.accountIdentifierDao().insertReplace(Builders.accountIdentifier(accountId = bankId, identifier = "5678"))
        val r = repo()

        r.ingestSmsBodies(
            listOf("تم قيد دفعة كليك بمبلغ 25.000 JOD من حساب 12345*5678"),
        )

        val row = db.transactionDao()
            .observeBetweenDays(Builders.epochDay(2025, 1, 1), Builders.epochDay(2027, 12, 31))
            .first()
            .single()
        assertEquals(bankId, row.accountId)
        // ARAB_CLICK_CONFIDENCE = 0.82 < CONFIDENCE_AUTO_MIN(0.85), so even with identifier mapped → needs_review.
        assertEquals(TxStatus.NEEDS_REVIEW, row.status)
        assertEquals(25_000L, row.amountMilliJod)
        assertEquals("5678", row.cardLast4)
    }

    @Test
    fun ingestSmsBodies_arabicWithdrawalSms_routesAsTransferToCashAccount() = runTest {
        aprilCycleId()
        // Wallet inserted first → lowest id → resolveDefaultCashAccountId() returns it.
        val walletId = db.accountDao().insert(Builders.account(name = "Wallet"))
        val bankId = db.accountDao().insert(Builders.account(name = "Bank"))
        db.accountIdentifierDao().insertReplace(Builders.accountIdentifier(accountId = bankId, identifier = "9999"))
        val r = repo()

        r.ingestSmsBodies(
            listOf(
                "تم قيد حركة سحب بمبلغ 100.000 JOD من حسابكم 12345*9999 لدى ATM بتاريخ 04/04/2026 الساعة 15:30",
            ),
        )

        val row = rowsInAprilCycle().single()
        assertEquals(bankId, row.accountId)
        assertEquals(walletId, row.transferAccountId)
        assertNull(row.categoryId)
        assertEquals(TxStatus.AUTO, row.status)
        assertEquals(100_000L, row.amountMilliJod)
    }

    // -------------------------------------------------------------------------------------
    // dedup / currency / ambiguity
    // -------------------------------------------------------------------------------------

    @Test
    fun ingestSmsBodies_duplicateOfExistingRow_doesNotInsertAgain() = runTest {
        aprilCycleId()
        // Pre-seed a row that should collide with the ingested SMS.
        db.transactionDao().insert(
            Builders.transaction(
                amountMilliJod = 12_410L,
                merchant = "Talabat",
                cardLast4 = "1234",
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 13 * 3600 + 52 * 60,
            ),
        )
        val r = repo()

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from Talabat for JOD 12.410 on 04-Apr-2026 at 13:52"),
        )

        assertEquals(1, rowsInAprilCycle().size)
    }

    @Test
    fun ingestSmsBodies_nonJodCurrency_convertsAndMarksNeedsReview() = runTest {
        aprilCycleId()
        val r = repo()

        // 100.000 USD → 100_000 milli-USD * 0.709 = 70_900 milli-JOD.
        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from Amazon for USD 100.000 on 04-Apr-2026 at 10:00"),
        )

        val row = rowsInAprilCycle().single()
        assertEquals("JOD", row.currency) // stored as JOD even though parsed USD
        assertEquals(70_900L, row.amountMilliJod)
        assertEquals(TxStatus.NEEDS_REVIEW, row.status)
    }

    @Test
    fun ingestSmsBodies_unknownCurrency_skipsInsert() = runTest {
        aprilCycleId()
        val r = repo()

        // XYZ is not in the converter map → toMilliJod returns null → insertIfNotDuplicate returns early.
        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from Amazon for XYZ 50.000 on 04-Apr-2026 at 10:00"),
        )

        assertEquals(0, rowsInAprilCycle().size)
    }

    @Test
    fun ingestSmsBodies_ambiguousMerchant_assignsNullCategoryAndNeedsReview() = runTest {
        val cycleId = aprilCycleId()
        val cat1 = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Groceries"))
        val cat2 = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Dining"))
        // Two prior Talabat rows mapped to two *different* category names → ambiguous.
        db.transactionDao().insert(
            Builders.transaction(merchant = "Talabat", categoryId = cat1, cardLast4 = "1111"),
        )
        db.transactionDao().insert(
            Builders.transaction(merchant = "Talabat", categoryId = cat2, cardLast4 = "2222", timeSecondOfDay = 100),
        )
        // Also have a rule for the token so we exercise the merchantIsAmbiguous short-circuit.
        db.ruleDao().insertReplace(Builders.rule(merchantToken = "talabat", categoryId = cat1))
        val r = repo()

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX9999 from Talabat for JOD 5.000 on 04-Apr-2026 at 11:00"),
        )

        val newRow = rowsInAprilCycle().first { it.cardLast4 == "9999" }
        assertNull(newRow.categoryId)
        assertEquals(TxStatus.NEEDS_REVIEW, newRow.status)
    }

    @Test
    fun ingestSmsBodies_ruleMatchesTokenInSameCycle_assignsCategoryAndAuto() = runTest {
        val cycleId = aprilCycleId()
        val groc = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Groceries"))
        db.ruleDao().insertReplace(Builders.rule(merchantToken = "carrefour", categoryId = groc))
        val accId = db.accountDao().insert(Builders.account(name = "Visa"))
        db.accountIdentifierDao().insertReplace(Builders.accountIdentifier(accountId = accId, identifier = "1234"))
        val r = repo()

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from Carrefour for JOD 8.500 on 04-Apr-2026 at 09:00"),
        )

        val row = rowsInAprilCycle().single()
        assertEquals(groc, row.categoryId)
        assertEquals(TxStatus.AUTO, row.status)
    }

    @Test
    fun ingestSmsBodies_unmappedIdentifier_fallsBackToMerchantHistoryAccount() = runTest {
        aprilCycleId()
        val accId = db.accountDao().insert(Builders.account(name = "Visa"))
        // Historical Carrefour row carries account_id = accId but the 9999 identifier is NOT mapped.
        db.transactionDao().insert(
            Builders.transaction(
                merchant = "Carrefour",
                cardLast4 = "0000",
                accountId = accId,
                dateEpochDay = Builders.epochDay(2026, 4, 1),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX9999 from Carrefour for JOD 6.000 on 04-Apr-2026 at 14:00"),
        )

        val newRow = rowsInAprilCycle().first { it.cardLast4 == "9999" }
        assertEquals(accId, newRow.accountId)
        // Identifier was unmapped, but the fallback set accountId — so identifierUnmapped is false → AUTO.
        assertEquals(TxStatus.AUTO, newRow.status)
    }

    // -------------------------------------------------------------------------------------
    // insertManualEntry / insertManualLine
    // -------------------------------------------------------------------------------------

    @Test
    fun insertManualEntry_noChosenAccount_usesFirstAccount() = runTest {
        val cycleId = aprilCycleId()
        // First account by id is the fallback default.
        val firstId = db.accountDao().insert(Builders.account(name = "Wallet"))
        val r = repo()

        val ok = r.insertManualEntry(
            merchantLabel = "Coffee",
            amountMilliJod = 2_500L,
            chosenCategoryId = null,
            cycleId = cycleId,
        )

        assertTrue(ok)
        val row = rowsInAprilCycle().single()
        assertEquals(firstId, row.accountId)
        assertEquals(TxSource.MANUAL, row.source)
        assertEquals(TxStatus.MANUAL, row.status)
        // Today is well outside the April cycle (date is 2026-06-04) → clamped to cycle end.
        assertTrue(row.dateEpochDay in Builders.epochDay(2026, 3, 20)..Builders.epochDay(2026, 4, 30))
    }

    @Test
    fun insertManualEntry_chosenAccountIdOverridesDefault() = runTest {
        val cycleId = aprilCycleId()
        db.accountDao().insert(Builders.account(name = "Default"))
        val pickedCard = db.accountDao().insert(Builders.account(name = "Picked Card"))
        val r = repo()

        r.insertManualEntry(
            merchantLabel = "Coffee",
            amountMilliJod = 2_500L,
            chosenCategoryId = null,
            cycleId = cycleId,
            chosenAccountId = pickedCard,
        )

        assertEquals(pickedCard, rowsInAprilCycle().single().accountId)
    }

    @Test
    fun insertManualEntry_emptyLabel_returnsFalseAndInsertsNothing() = runTest {
        val cycleId = aprilCycleId()
        val r = repo()
        assertFalse(r.insertManualEntry("   ", 1_000L, null, cycleId))
        assertEquals(0, rowsInAprilCycle().size)
    }

    @Test
    fun insertManualEntry_nonPositiveAmount_returnsFalse() = runTest {
        val cycleId = aprilCycleId()
        val r = repo()
        assertFalse(r.insertManualEntry("Coffee", 0L, null, cycleId))
        assertFalse(r.insertManualEntry("Coffee", -1L, null, cycleId))
    }

    @Test
    fun insertManualEntry_unknownCycle_returnsFalse() = runTest {
        val r = repo()
        assertFalse(r.insertManualEntry("Coffee", 2_500L, null, cycleId = 9999L))
    }

    @Test
    fun insertManualLine_parsesAndInsertsRow() = runTest {
        val cycleId = aprilCycleId()
        val r = repo()

        val ok = r.insertManualLine("Latte 3.250", chosenCategoryId = null, cycleId = cycleId)

        assertTrue(ok)
        val row = rowsInAprilCycle().single()
        assertEquals("Latte", row.merchant)
        assertEquals(3_250L, row.amountMilliJod)
        assertEquals(TxSource.MANUAL, row.source)
    }

    @Test
    fun insertManualLine_unparseableInput_returnsFalse() = runTest {
        val cycleId = aprilCycleId()
        val r = repo()
        assertFalse(r.insertManualLine("not parseable", chosenCategoryId = null, cycleId = cycleId))
        assertEquals(0, rowsInAprilCycle().size)
    }

    // -------------------------------------------------------------------------------------
    // updateTransaction / deleteTransaction
    // -------------------------------------------------------------------------------------

    @Test
    fun updateTransaction_persistsChangesAndRefreshesAlerts() = runTest {
        val cycleId = aprilCycleId()
        val id = db.transactionDao().insert(
            Builders.transaction(
                merchant = "Old",
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()
        val original = db.transactionDao().getById(id)!!

        r.updateTransaction(original.copy(merchant = "New", normalizedMerchant = "new"))

        assertEquals("New", db.transactionDao().getById(id)!!.merchant)
        coVerify { alertCoordinator.refreshAlerts(cycleId) }
    }

    @Test
    fun deleteTransaction_existingId_returnsTrueAndRemovesRow() = runTest {
        aprilCycleId()
        val id = db.transactionDao().insert(
            Builders.transaction(dateEpochDay = Builders.epochDay(2026, 4, 4), timeSecondOfDay = 100),
        )
        val r = repo()

        assertTrue(r.deleteTransaction(id))
        assertNull(db.transactionDao().getById(id))
    }

    @Test
    fun deleteTransaction_nonExistentId_returnsFalse() = runTest {
        aprilCycleId()
        val r = repo()
        assertFalse(r.deleteTransaction(9_999_999L))
    }

    // -------------------------------------------------------------------------------------
    // assignCategoryAndOptionalRule
    // -------------------------------------------------------------------------------------

    @Test
    fun assignCategoryAndOptionalRule_createRuleTrue_upsertsRuleWithUserCorrectionSource() = runTest {
        val cycleId = aprilCycleId()
        val cat = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Groceries"))
        val id = db.transactionDao().insert(
            Builders.transaction(
                merchant = "Carrefour",
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()

        r.assignCategoryAndOptionalRule(
            transactionId = id,
            categoryId = cat,
            createRule = true,
            backApplyUncategorizedSameCycle = false,
        )

        assertEquals(cat, db.transactionDao().getById(id)!!.categoryId)
        val rule = db.ruleDao().getByMerchantToken("carrefour")
        assertNotNull(rule)
        assertEquals(cat, rule!!.categoryId)
        assertEquals(RuleSource.USER_CORRECTION, rule.source)
    }

    @Test
    fun assignCategoryAndOptionalRule_createRuleFalse_doesNotInsertRule() = runTest {
        val cycleId = aprilCycleId()
        val cat = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Groceries"))
        val id = db.transactionDao().insert(
            Builders.transaction(
                merchant = "Carrefour",
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()

        r.assignCategoryAndOptionalRule(id, cat, createRule = false, backApplyUncategorizedSameCycle = false)

        assertNull(db.ruleDao().getByMerchantToken("carrefour"))
    }

    @Test
    fun assignCategoryAndOptionalRule_backApply_appliesToAllUncategorizedSameTokenInCycle() = runTest {
        val cycleId = aprilCycleId()
        val cat = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Groceries"))
        val triggerId = db.transactionDao().insert(
            Builders.transaction(merchant = "Carrefour", dateEpochDay = Builders.epochDay(2026, 4, 4), timeSecondOfDay = 100),
        )
        val sibling1 = db.transactionDao().insert(
            Builders.transaction(merchant = "Carrefour", dateEpochDay = Builders.epochDay(2026, 4, 5), timeSecondOfDay = 200),
        )
        val sibling2 = db.transactionDao().insert(
            Builders.transaction(merchant = "Carrefour", dateEpochDay = Builders.epochDay(2026, 4, 6), timeSecondOfDay = 300),
        )
        // Outside the cycle — must NOT be touched.
        val outsider = db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = Builders.epochDay(2026, 1, 1),
                endEpochDay = Builders.epochDay(2026, 2, 28),
                label = "Earlier",
            ),
        )
        val unchanged = db.transactionDao().insert(
            Builders.transaction(merchant = "Carrefour", dateEpochDay = Builders.epochDay(2026, 2, 1), timeSecondOfDay = 100),
        )
        val r = repo()

        r.assignCategoryAndOptionalRule(triggerId, cat, createRule = false, backApplyUncategorizedSameCycle = true)

        assertEquals(cat, db.transactionDao().getById(triggerId)!!.categoryId)
        assertEquals(cat, db.transactionDao().getById(sibling1)!!.categoryId)
        assertEquals(cat, db.transactionDao().getById(sibling2)!!.categoryId)
        assertNull(db.transactionDao().getById(unchanged)!!.categoryId)
        // cycleId reference is used in the assertion above implicitly; outsider/cycleId silence lint.
        assertTrue(cycleId > 0 && outsider > 0)
    }

    @Test
    fun assignCategoryAndOptionalRule_unknownTransactionId_isNoOp() = runTest {
        aprilCycleId()
        val r = repo()
        r.assignCategoryAndOptionalRule(123_456L, 1L, createRule = true, backApplyUncategorizedSameCycle = true)
        // Rule must not have been inserted because the txn lookup short-circuited.
        assertNull(db.ruleDao().getByMerchantToken("anything"))
    }

    // -------------------------------------------------------------------------------------
    // assignAccountAndOptionalIdentifierMapping
    // -------------------------------------------------------------------------------------

    @Test
    fun assignAccountAndOptionalIdentifierMapping_createMapping_persistsIdentifier() = runTest {
        aprilCycleId()
        val accId = db.accountDao().insert(Builders.account(name = "Visa"))
        val id = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "4242",
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()

        val touched = r.assignAccountAndOptionalIdentifierMapping(
            transactionId = id,
            accountId = accId,
            createIdentifierMapping = true,
            backApplyUnassignedSameCycle = false,
        )

        assertEquals(0, touched)
        assertEquals(accId, db.transactionDao().getById(id)!!.accountId)
        val mapping = db.accountIdentifierDao().getByIdentifier("4242")
        assertNotNull(mapping)
        assertEquals(accId, mapping!!.accountId)
    }

    @Test
    fun assignAccountAndOptionalIdentifierMapping_noMapping_doesNotInsertIdentifier() = runTest {
        aprilCycleId()
        val accId = db.accountDao().insert(Builders.account(name = "Visa"))
        val id = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = "4242",
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()

        r.assignAccountAndOptionalIdentifierMapping(id, accId, createIdentifierMapping = false, backApplyUnassignedSameCycle = false)

        assertNull(db.accountIdentifierDao().getByIdentifier("4242"))
    }

    @Test
    fun assignAccountAndOptionalIdentifierMapping_backApply_touchesSiblingsWithSameIdentifier() = runTest {
        aprilCycleId()
        val accId = db.accountDao().insert(Builders.account(name = "Visa"))
        val trigger = db.transactionDao().insert(
            Builders.transaction(cardLast4 = "4242", dateEpochDay = Builders.epochDay(2026, 4, 4), timeSecondOfDay = 100),
        )
        val sib1 = db.transactionDao().insert(
            Builders.transaction(cardLast4 = "4242", merchant = "Other1", dateEpochDay = Builders.epochDay(2026, 4, 5), timeSecondOfDay = 200),
        )
        val sib2 = db.transactionDao().insert(
            Builders.transaction(cardLast4 = "4242", merchant = "Other2", dateEpochDay = Builders.epochDay(2026, 4, 6), timeSecondOfDay = 300),
        )
        val differentCard = db.transactionDao().insert(
            Builders.transaction(cardLast4 = "9999", merchant = "Z", dateEpochDay = Builders.epochDay(2026, 4, 7), timeSecondOfDay = 400),
        )
        val r = repo()

        val touched = r.assignAccountAndOptionalIdentifierMapping(
            trigger, accId, createIdentifierMapping = false, backApplyUnassignedSameCycle = true,
        )

        assertEquals(2, touched)
        assertEquals(accId, db.transactionDao().getById(sib1)!!.accountId)
        assertEquals(accId, db.transactionDao().getById(sib2)!!.accountId)
        assertNull(db.transactionDao().getById(differentCard)!!.accountId)
    }

    @Test
    fun assignAccountAndOptionalIdentifierMapping_unknownTransactionId_returnsZero() = runTest {
        aprilCycleId()
        val r = repo()
        assertEquals(
            0,
            r.assignAccountAndOptionalIdentifierMapping(9_999L, 1L, createIdentifierMapping = true, backApplyUnassignedSameCycle = true),
        )
    }

    @Test
    fun assignAccountAndOptionalIdentifierMapping_nullCardLast4_skipsMappingAndBackApply() = runTest {
        aprilCycleId()
        val accId = db.accountDao().insert(Builders.account(name = "Wallet"))
        val id = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = null,
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()

        val touched = r.assignAccountAndOptionalIdentifierMapping(
            id, accId, createIdentifierMapping = true, backApplyUnassignedSameCycle = true,
        )

        assertEquals(0, touched)
        assertEquals(accId, db.transactionDao().getById(id)!!.accountId)
    }

    // -------------------------------------------------------------------------------------
    // Count helpers
    // -------------------------------------------------------------------------------------

    @Test
    fun countCategoryBackApplyCandidatesForTransaction_excludesSelfFromCount() = runTest {
        aprilCycleId()
        val ids = (0 until 4).map { i ->
            db.transactionDao().insert(
                Builders.transaction(
                    merchant = "Carrefour",
                    categoryId = null,
                    dateEpochDay = Builders.epochDay(2026, 4, 4 + i),
                    timeSecondOfDay = 100 + i,
                ),
            )
        }
        val r = repo()
        // 4 total rows sharing the token, all uncategorized → count should be 4 - 1 = 3.
        assertEquals(3, r.countCategoryBackApplyCandidatesForTransaction(ids.first()))
    }

    @Test
    fun countCategoryBackApplyCandidatesForTransaction_unknownId_returnsZero() = runTest {
        aprilCycleId()
        val r = repo()
        assertEquals(0, r.countCategoryBackApplyCandidatesForTransaction(9_999L))
    }

    @Test
    fun countBackApplyCandidatesForTransaction_byCardLast4_excludesSelf() = runTest {
        aprilCycleId()
        val ids = (0 until 3).map { i ->
            db.transactionDao().insert(
                Builders.transaction(
                    cardLast4 = "4242",
                    merchant = "Various $i",
                    dateEpochDay = Builders.epochDay(2026, 4, 4 + i),
                    timeSecondOfDay = 100 + i,
                ),
            )
        }
        val r = repo()
        // 3 rows sharing card_last4=4242, all unassigned → 3 - 1 = 2.
        assertEquals(2, r.countBackApplyCandidatesForTransaction(ids.first()))
    }

    @Test
    fun countBackApplyCandidatesForTransaction_nullCardLast4_returnsZero() = runTest {
        aprilCycleId()
        val id = db.transactionDao().insert(
            Builders.transaction(
                cardLast4 = null,
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()
        assertEquals(0, r.countBackApplyCandidatesForTransaction(id))
    }

    @Test
    fun countBackApplyCandidatesForTransaction_unknownId_returnsZero() = runTest {
        val r = repo()
        assertEquals(0, r.countBackApplyCandidatesForTransaction(9_999L))
    }

    // -------------------------------------------------------------------------------------
    // resolveDefaultCashAccountId fallback (via insertManualEntry)
    // -------------------------------------------------------------------------------------

    @Test
    fun resolveDefaultCashAccountId_fallsBackToFirstAccountInTable() = runTest {
        val cycleId = aprilCycleId()
        // firstId() returns the lowest id (i.e. the first inserted).
        val firstAcc = db.accountDao().insert(Builders.account(name = "Cash"))
        db.accountDao().insert(Builders.account(name = "Bank"))
        val r = repo()

        r.insertManualEntry("Coffee", 2_500L, null, cycleId)

        assertEquals(firstAcc, rowsInAprilCycle().single().accountId)
    }

    // -------------------------------------------------------------------------------------
    // getTransaction / observeTransactionsInCycle / observeNeedsReviewCountInCycle
    // -------------------------------------------------------------------------------------

    @Test
    fun getTransaction_returnsExistingEntityOrNull() = runTest {
        aprilCycleId()
        val r = repo()
        val id = db.transactionDao().insert(
            Builders.transaction(
                merchant = "Hi",
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        assertEquals("Hi", r.getTransaction(id)!!.merchant)
        assertNull(r.getTransaction(9_999L))
    }

    @Test
    fun observeTransactionsInCycle_unknownCycleId_emitsEmptyList() = runTest {
        val r = repo()
        assertEquals(emptyList<Any>(), r.observeTransactionsInCycle(9_999L).first())
    }

    @Test
    fun observeTransactionsInCycle_returnsRowsInRange() = runTest {
        val cycleId = aprilCycleId()
        db.transactionDao().insert(
            Builders.transaction(dateEpochDay = Builders.epochDay(2026, 4, 4), timeSecondOfDay = 100),
        )
        // Outside the April cycle.
        db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = Builders.epochDay(2026, 1, 1),
                endEpochDay = Builders.epochDay(2026, 2, 28),
                label = "Earlier",
            ),
        )
        db.transactionDao().insert(
            Builders.transaction(dateEpochDay = Builders.epochDay(2026, 2, 15), timeSecondOfDay = 100),
        )
        val r = repo()
        assertEquals(1, r.observeTransactionsInCycle(cycleId).first().size)
    }

    @Test
    fun observeNeedsReviewCountInCycle_unknownCycle_emitsZero() = runTest {
        val r = repo()
        assertEquals(0, r.observeNeedsReviewCountInCycle(9_999L).first())
    }

    @Test
    fun observeNeedsReviewCountInCycle_countsNeedsReviewRowsInRange() = runTest {
        val cycleId = aprilCycleId()
        // Two needs_review rows in cycle, one auto in cycle, one needs_review outside.
        db.transactionDao().insert(
            Builders.transaction(
                status = TxStatus.NEEDS_REVIEW,
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        db.transactionDao().insert(
            Builders.transaction(
                status = TxStatus.NEEDS_REVIEW,
                merchant = "Other",
                dateEpochDay = Builders.epochDay(2026, 4, 5),
                timeSecondOfDay = 200,
            ),
        )
        db.transactionDao().insert(
            Builders.transaction(
                status = TxStatus.AUTO,
                categoryId = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "X")),
                merchant = "Auto",
                dateEpochDay = Builders.epochDay(2026, 4, 6),
                timeSecondOfDay = 300,
            ),
        )
        db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = Builders.epochDay(2026, 1, 1),
                endEpochDay = Builders.epochDay(2026, 2, 28),
                label = "Earlier",
            ),
        )
        db.transactionDao().insert(
            Builders.transaction(
                status = TxStatus.NEEDS_REVIEW,
                merchant = "Outside",
                dateEpochDay = Builders.epochDay(2026, 2, 1),
                timeSecondOfDay = 100,
            ),
        )
        val r = repo()
        assertEquals(2, r.observeNeedsReviewCountInCycle(cycleId).first())
    }

    @Test
    fun observeNeedsReviewCount_globalCountIncludesAllRows() = runTest {
        aprilCycleId()
        db.transactionDao().insert(
            Builders.transaction(
                status = TxStatus.NEEDS_REVIEW,
                dateEpochDay = Builders.epochDay(2026, 4, 4),
                timeSecondOfDay = 100,
            ),
        )
        // Auto with a category is not needs-review.
        val cat = db.categoryDao().insert(
            Builders.category(cycleId = db.cycleDao().getAll().first().id, name = "Other"),
        )
        db.transactionDao().insert(
            Builders.transaction(
                status = TxStatus.AUTO,
                categoryId = cat,
                merchant = "Auto",
                dateEpochDay = Builders.epochDay(2026, 4, 6),
                timeSecondOfDay = 300,
            ),
        )
        val r = repo()
        assertEquals(1, r.observeNeedsReviewCount().first())
    }

    // -------------------------------------------------------------------------------------
    // accounts disabled
    // -------------------------------------------------------------------------------------

    @Test
    fun ingestSmsBodies_accountsDisabled_unlinkedCardIsNotHeldForReview() = runTest {
        aprilCycleId()
        val bankId = db.accountDao().insert(Builders.account(name = "Bank"))
        db.accountIdentifierDao().insertReplace(Builders.accountIdentifier(accountId = bankId, identifier = "1234"))
        val r = repo(accountsEnabled = false)

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from Talabat for JOD 12.410 on 04-Apr-2026 at 13:52"),
        )

        val row = rowsInAprilCycle().single()
        assertNull(row.accountId)
        assertEquals(TxStatus.AUTO, row.status)
    }

    @Test
    fun ingestSmsBodies_accountsDisabled_withdrawalIsOrdinarySpend() = runTest {
        val cycleId = aprilCycleId()
        db.accountDao().insert(Builders.account(name = "Wallet"))
        val cat = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Cash"))
        db.ruleDao().insertReplace(Builders.rule(merchantToken = "atm", categoryId = cat))
        val r = repo(accountsEnabled = false)

        r.ingestSmsBodies(
            listOf(
                "تم قيد حركة سحب بمبلغ 100.000 JOD من حسابكم 12345*9999 لدى ATM بتاريخ 04/04/2026 الساعة 15:30",
            ),
        )

        val row = rowsInAprilCycle().single()
        assertNull(row.accountId)
        assertNull(row.transferAccountId)
        assertEquals(cat, row.categoryId)
    }

    @Test
    fun insertManualEntry_accountsDisabled_leavesAccountNull() = runTest {
        val cycleId = aprilCycleId()
        db.accountDao().insert(Builders.account(name = "Wallet"))
        val r = repo(accountsEnabled = false)

        assertTrue(r.insertManualEntry("Coffee", 3_000L, null, cycleId, chosenAccountId = 1L))

        assertNull(rowsInAprilCycle().single().accountId)
    }

    @Test
    fun insertManualEntry_amountAboveCeiling_returnsFalse() = runTest {
        val cycleId = aprilCycleId()
        val r = repo()

        assertFalse(r.insertManualEntry("Typo", 99_999_999_999_000L, null, cycleId))

        assertTrue(rowsInAprilCycle().isEmpty())
    }

    // -------------------------------------------------------------------------------------
    // SMS without a timestamp in the body
    // -------------------------------------------------------------------------------------

    @Test
    fun ingestSms_clickSmsWithoutDate_usesReceivedTimeAndDedupsOnReimport() = runTest {
        aprilCycleId()
        val zone = java.time.ZoneId.systemDefault()
        val receivedAt = java.time.LocalDateTime.of(2026, 4, 4, 13, 52).atZone(zone).toInstant().toEpochMilli()
        val sms = IncomingSms("تم قيد دفعة كليك بمبلغ 25.000 JOD من حساب 12345*5678", receivedAt)
        val r = repo(accountsEnabled = false)

        r.ingestSms(listOf(sms))
        // Inbox import of the same message, any amount of wall-clock time later.
        r.ingestSms(listOf(sms))

        val row = rowsInAprilCycle().single()
        assertEquals(Builders.epochDay(2026, 4, 4), row.dateEpochDay)
        assertEquals(13 * 3600 + 52 * 60, row.timeSecondOfDay)
    }

    // -------------------------------------------------------------------------------------
    // catch-all merchant token
    // -------------------------------------------------------------------------------------

    @Test
    fun ingestSmsBodies_arabicMerchants_doNotShareOneRule() = runTest {
        val cycleId = aprilCycleId()
        val transfers = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Transfers"))
        val id = db.transactionDao().insert(
            Builders.transaction(merchant = "كليك", dateEpochDay = Builders.epochDay(2026, 4, 3)),
        )
        val r = repo(accountsEnabled = false)
        r.assignCategoryAndOptionalRule(id, transfers, createRule = true, backApplyUncategorizedSameCycle = false)

        r.ingestSmsBodies(
            listOf("A Trx using Card XXXX1234 from مطعم هاشم for JOD 3.000 on 04-Apr-2026 at 16:30"),
        )

        val restaurant = rowsInAprilCycle().single { it.merchant == "مطعم هاشم" }
        assertNull(restaurant.categoryId)
    }

    @Test
    fun assignCategoryAndOptionalRule_unknownToken_createsNoRuleAndSkipsBackApply() = runTest {
        val cycleId = aprilCycleId()
        val cat = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Misc"))
        val day = Builders.epochDay(2026, 4, 4)
        val id = db.transactionDao().insert(
            Builders.transaction(merchant = "***", dateEpochDay = day, timeSecondOfDay = 100),
        )
        val otherId = db.transactionDao().insert(
            Builders.transaction(merchant = "---", dateEpochDay = day, timeSecondOfDay = 200),
        )
        val r = repo()

        r.assignCategoryAndOptionalRule(id, cat, createRule = true, backApplyUncategorizedSameCycle = true)

        assertEquals(cat, db.transactionDao().getById(id)!!.categoryId)
        assertNull(db.ruleDao().getByMerchantToken("unknown"))
        assertNull(db.transactionDao().getById(otherId)!!.categoryId)
    }

    // -------------------------------------------------------------------------------------
    // runStartupMaintenance
    // -------------------------------------------------------------------------------------

    @Test
    fun runStartupMaintenance_repairsUnknownTokensAndDropsCatchAllRule() = runTest {
        val cycleId = aprilCycleId()
        val cat = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Transfers"))
        val id = db.transactionDao().insert(
            Builders.transaction(merchant = "كليك").copy(normalizedMerchantToken = "unknown"),
        )
        db.ruleDao().insertReplace(Builders.rule(merchantToken = "unknown", categoryId = cat))

        repo(accountsEnabled = false).runStartupMaintenance()

        assertEquals("كليك", db.transactionDao().getById(id)!!.normalizedMerchantToken)
        assertNull(db.ruleDao().getByMerchantToken("unknown"))
    }

    @Test
    fun runStartupMaintenance_accountsDisabled_releasesRowsHeldOnlyForAccountReasons() = runTest {
        aprilCycleId()
        val dao = db.transactionDao()
        val jod = "A Trx using Card XXXX1234 from Talabat for JOD 12.410 on 04-Apr-2026 at 13:52"
        val usd = "A Trx using Card XXXX1234 from Amazon for USD 100.000 on 04-Apr-2026 at 10:00"
        val heldForAccount = dao.insert(
            Builders.transaction(merchant = "Talabat", status = TxStatus.NEEDS_REVIEW, rawSms = jod, timeSecondOfDay = 1),
        )
        val foreign = dao.insert(
            Builders.transaction(merchant = "Amazon", status = TxStatus.NEEDS_REVIEW, rawSms = usd, timeSecondOfDay = 2),
        )
        val bankId = db.accountDao().insert(Builders.account(name = "Bank"))
        val linkedLater = dao.insert(
            Builders.transaction(
                merchant = "Zara",
                status = TxStatus.NEEDS_REVIEW,
                rawSms = jod,
                accountId = bankId,
                timeSecondOfDay = 5,
            ),
        )
        val lowConfidence = dao.insert(
            Builders.transaction(
                merchant = "كليك",
                status = TxStatus.NEEDS_REVIEW,
                confidence = 0.82f,
                rawSms = "تم قيد دفعة كليك بمبلغ 25.000 JOD من حساب 12345*5678",
                timeSecondOfDay = 3,
            ),
        )
        val manual = dao.insert(
            Builders.transaction(
                merchant = "Coffee",
                source = TxSource.MANUAL,
                status = TxStatus.NEEDS_REVIEW,
                rawSms = null,
                cardLast4 = null,
                timeSecondOfDay = 4,
            ),
        )

        repo(accountsEnabled = false).runStartupMaintenance()

        assertEquals(TxStatus.AUTO, dao.getById(heldForAccount)!!.status)
        assertEquals(TxStatus.AUTO, dao.getById(linkedLater)!!.status)
        assertEquals(TxStatus.NEEDS_REVIEW, dao.getById(foreign)!!.status)
        assertEquals(TxStatus.NEEDS_REVIEW, dao.getById(lowConfidence)!!.status)
        assertEquals(TxStatus.MANUAL, dao.getById(manual)!!.status)
    }

    @Test
    fun runStartupMaintenance_accountsEnabled_holdsRowsWithoutAccount() = runTest {
        aprilCycleId()
        val id = db.transactionDao().insert(Builders.transaction(status = TxStatus.AUTO))

        repo(accountsEnabled = true).runStartupMaintenance()

        assertEquals(TxStatus.NEEDS_REVIEW, db.transactionDao().getById(id)!!.status)
    }
}
