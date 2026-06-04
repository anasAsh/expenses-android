package com.anasexpenses.budget.sms.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RegexBankSmsParserWithdrawalTest {

    @Test
    fun arabicWithdrawalSms_parsesUserSample() {
        // Withdrawal-shape fixture: same structure as real bank SMS but with placeholder
        // values (account suffix, balance, REF) — verifies parser, not real data.
        val raw =
            "JO\nتم قيد حركة سحب بمبلغ 400.000 JOD من حسابكم 500*9876 لدى Galleria Mall بتاريخ 31/05/2026 الساعة 15:18 .الرصيد المتوفر 1234.500 .\n REF 0000000000"

        val outcome = RegexBankSmsParser.parseArabAccountWithdrawal(raw)

        assertTrue("expected Success, got $outcome", outcome is ParseOutcome.Success)
        val success = outcome as ParseOutcome.Success
        val f = success.fields
        assertEquals(400_000L, f.amountMilliJod)
        assertEquals("JOD", f.currency)
        assertEquals("9876", f.cardLast4)
        assertEquals("Galleria Mall", f.merchantRaw)
        assertEquals(LocalDate.of(2026, 5, 31).toEpochDay(), f.dateEpochDay)
        assertEquals(15 * 3600 + 18 * 60, f.timeSecondOfDay)
        assertTrue("withdrawal must mark isTransfer", f.isTransfer)
    }

    @Test
    fun clickCreditSms_isNotMisreadAsWithdrawal() {
        val raw = "JO تم قيد دفعة كليك بمبلغ 250.000 JOD من حساب 500*9876 الرصيد 1500.000 JOD"
        val outcome = RegexBankSmsParser.parseArabAccountWithdrawal(raw)
        assertTrue("click SMS must not match withdrawal regex", outcome is ParseOutcome.NoMatch)
    }

    @Test
    fun englishCardSms_isNotMisreadAsWithdrawal() {
        val raw = "A Trx using Card XXXX4259 from Talabat for JOD 12.410 on 04-Apr-2026 at 13:52"
        val outcome = RegexBankSmsParser.parseArabAccountWithdrawal(raw)
        assertTrue(outcome is ParseOutcome.NoMatch)
    }

    @Test
    fun successResult_setsIsTransferTrue_forRegression() {
        val raw =
            "تم قيد حركة سحب بمبلغ 50.000 JOD من حسابكم 500*9999 لدى ATM-XYZ بتاريخ 01/01/2026 الساعة 09:05"
        val outcome = RegexBankSmsParser.parseArabAccountWithdrawal(raw) as ParseOutcome.Success
        assertTrue(outcome.fields.isTransfer)
        // Sanity: regular click parse path should NOT spuriously claim this is a transfer if the
        // parser somehow matched.
        val clickAttempt = RegexBankSmsParser.parseArabClickCredit(raw)
        if (clickAttempt is ParseOutcome.Success) {
            assertFalse(
                "click parser must not set isTransfer for a withdrawal SMS",
                clickAttempt.fields.isTransfer,
            )
        }
    }
}
