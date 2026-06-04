package com.anasexpenses.budget.domain.manual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/** Pure parser tests for [ManualLineParser.parse] — PRD §4.4 `coffee 3`, `rent 500`. */
@RunWith(JUnit4::class)
class ManualLineParserTest {

    @Test
    fun parse_simpleIntegerAmount_returnsLabelAndMilliJod() {
        val result = ManualLineParser.parse("coffee 3")
        assertEquals("coffee" to 3_000L, result)
    }

    @Test
    fun parse_threeDecimalAmount_returnsExactMilliJod() {
        val result = ManualLineParser.parse("carrefour 12.345")
        assertEquals("carrefour" to 12_345L, result)
    }

    @Test
    fun parse_commaInAmount_returnsNull() {
        // The amount-capturing regex ([\d.]+) doesn't accept commas, even though the
        // implementation does a comma→dot swap on the captured group later. A 7,500-style
        // string therefore fails the outer match → null. Pin this behavior.
        assertEquals(null, ManualLineParser.parse("groceries 7,500"))
    }

    @Test
    fun parse_multiWordLabel_keepsAllButLastTokenAsLabel() {
        val result = ManualLineParser.parse("home depot 42.000")
        assertEquals("home depot" to 42_000L, result)
    }

    @Test
    fun parse_leadingAndTrailingWhitespace_isTrimmed() {
        val result = ManualLineParser.parse("   coffee 3   ")
        assertEquals("coffee" to 3_000L, result)
    }

    @Test
    fun parse_noAmount_returnsNull() {
        assertNull(ManualLineParser.parse("coffee"))
    }

    @Test
    fun parse_emptyString_returnsNull() {
        assertNull(ManualLineParser.parse(""))
    }

    @Test
    fun parse_amountOnly_returnsNull() {
        // No label token in front of the number → regex doesn't match (.+? requires ≥1 char).
        assertNull(ManualLineParser.parse("12.000"))
    }

    @Test
    fun parse_nonNumericAmount_returnsNull() {
        // Trailing token must be digits/dots only — letters fail the regex.
        assertNull(ManualLineParser.parse("coffee abc"))
    }

    @Test
    fun parse_amountWithTooManyDecimals_returnsNull() {
        // JodMoney.parseToMilliJod uses RoundingMode.UNNECESSARY, so >3dp throws and parse returns null.
        assertNull(ManualLineParser.parse("coffee 1.23456"))
    }
}
