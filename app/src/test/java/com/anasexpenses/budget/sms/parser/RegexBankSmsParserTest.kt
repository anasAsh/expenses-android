package com.anasexpenses.budget.sms.parser

import com.anasexpenses.budget.data.BudgetSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RegexBankSmsParserTest {

    @Test
    fun arabBankGoldenSms_parsesPrdSample() {
        val raw =
            "A Trx using Card XXXX4259 from Talabat for JOD 12.410 on 04-Apr-2026 at 13:52 GMT+3. Available balance is JOD 6951.447."

        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, raw)

        assertTrue(outcome is ParseOutcome.Success)
        val success = outcome as ParseOutcome.Success
        assertEquals(0.95f, success.confidence, 0.001f)

        val f = success.fields
        assertEquals("4259", f.cardLast4)
        assertEquals("Talabat", f.merchantRaw)
        assertEquals(12_410L, f.amountMilliJod)
        assertEquals("JOD", f.currency)
        assertEquals(LocalDate.of(2026, 4, 4).toEpochDay(), f.dateEpochDay)
        assertEquals(13 * 3600 + 52 * 60, f.timeSecondOfDay)
    }

    @Test
    fun arabBankEnglishSmsSecondSample_parsesFields() {
        val raw =
            "A Trx using Card XXXX1111 from CARREFOUR AMMAN for JOD 55.000 on 28-Apr-2026 at 09:15 GMT+3. Available balance is JOD 1000.000."

        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, raw)

        assertTrue(outcome is ParseOutcome.Success)
        val success = outcome as ParseOutcome.Success
        val f = success.fields
        assertEquals("1111", f.cardLast4)
        assertEquals("CARREFOUR AMMAN", f.merchantRaw)
        assertEquals(55_000L, f.amountMilliJod)
        assertEquals(LocalDate.of(2026, 4, 28).toEpochDay(), f.dateEpochDay)
        assertEquals(9 * 3600 + 15 * 60, f.timeSecondOfDay)
    }

    @Test
    fun arabBankEnglishSms_withoutTimezoneSuffix_stillParses() {
        val raw =
            "A Trx using Card XXXX2222 from TEST MERCHANT for JOD 1.000 on 01-May-2026 at 10:00. Available balance is JOD 5."

        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("2222", f.cardLast4)
        assertEquals("TEST MERCHANT", f.merchantRaw)
        assertEquals(1_000L, f.amountMilliJod)
        assertEquals("JOD", f.currency)
    }

    @Test
    fun arabBankEnglishSms_nonJodCurrency_parsesCurrencyAndAmount() {
        val raw =
            "A Trx using Card XXXX9876 from APPLE.COM for USD 10.500 on 02-May-2026 at 20:30 GMT+3."

        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("9876", f.cardLast4)
        assertEquals("APPLE.COM", f.merchantRaw)
        assertEquals(10_500L, f.amountMilliJod)
        assertEquals("USD", f.currency)
    }

    @Test
    fun arabBankArabicClickCredit_parsesAmountCardAndUsesFallbackClockFields() {
        val raw =
            """
            JO
            تم قيد دفعة كليك بمبلغ 250.000 JOD من حساب 500*9876 الرصيد 1500.000 JOD
            """.trimIndent()

        val day = LocalDate.of(2026, 4, 29).toEpochDay()
        val sec = 14 * 3600 + 30 * 60
        val outcome = RegexBankSmsParser.parseArabClickCredit(raw, day, sec)

        assertTrue(outcome is ParseOutcome.Success)
        val success = outcome as ParseOutcome.Success
        assertEquals(0.82f, success.confidence, 0.001f)
        val f = success.fields
        assertEquals("9876", f.cardLast4)
        assertEquals("كليك", f.merchantRaw)
        assertEquals(250_000L, f.amountMilliJod)
        assertEquals("JOD", f.currency)
        assertEquals(day, f.dateEpochDay)
        assertEquals(sec, f.timeSecondOfDay)
    }

    @Test
    fun arabBankArabicClickCredit_withoutBalanceLine_parses() {
        val raw =
            "تم قيد دفعة كليك بمبلغ 100.500 JOD من حساب 500*4242 شكراً لاستخدامكم"

        val outcome = RegexBankSmsParser.parseArabClickCredit(raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("4242", f.cardLast4)
        assertEquals(100_500L, f.amountMilliJod)
    }

    @Test
    fun arabBankArabicClickCredit_userSampleExact_multiline_parses() {
        val raw =
            """
            JO
            تم قيد دفعة كليك بمبلغ 250.000 JOD من حساب 500*9876 الرصيد 1500.000 JOD
            """.trimIndent()

        val outcome = RegexBankSmsParser.parseArabClickCredit(raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("9876", f.cardLast4)
        assertEquals(250_000L, f.amountMilliJod)
    }

    @Test
    fun arabBankArabicClickCredit_loosePattern_extraTextBetweenChunks_parses() {
        val raw =
            "عرضنا لكم كليك\nبمبلغ 50.000 JOD — تنبيه\nمن حساب جاري 900*5566 نهاية"

        val outcome = RegexBankSmsParser.parseArabClickCredit(raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("5566", f.cardLast4)
        assertEquals(50_000L, f.amountMilliJod)
    }

    // ---------- Added edge-case tests ----------

    @Test
    fun parse_englishCardSms_withGmtTimezoneSuffix_extractsDateAndTimeCorrectly() {
        val raw =
            "A Trx using Card XXXX0001 from Talabat for JOD 3.500 on 10-Jun-2026 at 18:45 GMT+3. Available balance is JOD 100.000."

        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("0001", f.cardLast4)
        assertEquals("Talabat", f.merchantRaw)
        assertEquals(3_500L, f.amountMilliJod)
        assertEquals(LocalDate.of(2026, 6, 10).toEpochDay(), f.dateEpochDay)
        assertEquals(18 * 3600 + 45 * 60, f.timeSecondOfDay)
    }

    @Test
    fun parse_englishCardSms_withoutTrailingBalanceClause_stillParses() {
        // No "Available balance is..." trailer. The regex pattern only requires the
        // leading "Trx ... on DATE at TIME" portion, so the trailing clause is optional.
        val raw =
            "A Trx using Card XXXX0002 from Carrefour for JOD 7.250 on 11-Jun-2026 at 09:00"

        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("0002", f.cardLast4)
        assertEquals("Carrefour", f.merchantRaw)
        assertEquals(7_250L, f.amountMilliJod)
        assertEquals("JOD", f.currency)
    }

    @Test
    fun parse_englishCardSms_lowercaseTrxAndCard_caseInsensitiveMatch() {
        // The seeded regex uses (?i) so `trx`/`card` lowercase variants still match.
        val raw =
            "A trx using card XXXX0003 from amazon for JOD 12.000 on 12-Jun-2026 at 11:30 GMT+3."

        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("0003", f.cardLast4)
        assertEquals("amazon", f.merchantRaw)
        assertEquals(12_000L, f.amountMilliJod)
    }

    @Test
    fun parseArabClickCredit_loosePunctuationBetweenChunks_thirdPatternMatches() {
        // Third pattern: matches when extra clauses sit between كليك, بمبلغ, and *NNNN.
        val raw =
            "إشعار كليك — العميل العزيز،\nبمبلغ 12.345 JOD تمت المعاملة\nمن حساب 123*7788 شكراً."

        val outcome = RegexBankSmsParser.parseArabClickCredit(raw)

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("7788", f.cardLast4)
        assertEquals(12_345L, f.amountMilliJod)
        assertEquals("JOD", f.currency)
    }

    @Test
    fun parseArabClickCredit_noFallbacksProvided_usesNowClockFieldsWithinSaneRange() {
        // When the SMS has no inline timestamp and the caller passes no fallbacks,
        // the parser uses LocalDate.now / LocalTime.now. Assert the resulting fields
        // are within today's bounds so we exercise the default branch.
        val raw =
            "تم قيد دفعة كليك بمبلغ 9.000 JOD من حساب 500*1212"

        val before = LocalDate.now().toEpochDay()
        val outcome = RegexBankSmsParser.parseArabClickCredit(raw)
        val after = LocalDate.now().toEpochDay()

        assertTrue(outcome is ParseOutcome.Success)
        val f = (outcome as ParseOutcome.Success).fields
        assertEquals("1212", f.cardLast4)
        assertEquals(9_000L, f.amountMilliJod)
        assertTrue("date $before..$after, got ${f.dateEpochDay}", f.dateEpochDay in before..after)
        assertTrue("seconds in day range", f.timeSecondOfDay in 0..(24 * 3600))
    }

    @Test
    fun parseArabClickCredit_garbageBody_returnsNoMatch() {
        val outcome = RegexBankSmsParser.parseArabClickCredit("hello world, this is not a bank SMS")

        assertTrue(outcome is ParseOutcome.NoMatch)
    }

    @Test
    fun parseArabAccountWithdrawal_garbageBody_returnsNoMatch() {
        val outcome = RegexBankSmsParser.parseArabAccountWithdrawal("nothing to see here")

        assertTrue(outcome is ParseOutcome.NoMatch)
    }

    @Test
    fun parse_englishRegex_garbageBody_returnsNoMatch() {
        val outcome = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, "hello world")

        assertTrue(outcome is ParseOutcome.NoMatch)
    }
}
