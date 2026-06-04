package com.anasexpenses.budget.domain.dedup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Pure-function coverage for [DedupHash.hash]. Identical inputs must hash identically; any
 * change to card / amount / time / merchant token must produce a different hash so the dedup
 * key is unique enough for pending↔settled linking (PRD §4.2).
 */
@RunWith(JUnit4::class)
class DedupHashTest {

    private val card = "1234"
    private val amount = 12_410L
    private val instant = 1_700_000_000_000L
    private val token = "carrefour"

    @Test
    fun hash_sameInputs_returnsSameHexString() {
        assertEquals(
            DedupHash.hash(card, amount, instant, token),
            DedupHash.hash(card, amount, instant, token),
        )
    }

    @Test
    fun hash_output_isLowercaseHex64Chars() {
        val h = DedupHash.hash(card, amount, instant, token)
        assertEquals("SHA-256 hex should be 64 chars", 64, h.length)
        assertTrue("hash should be lowercase hex", h.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun hash_differingCard_changesHash() {
        assertNotEquals(
            DedupHash.hash(card, amount, instant, token),
            DedupHash.hash("9999", amount, instant, token),
        )
    }

    @Test
    fun hash_differingAmount_changesHash() {
        assertNotEquals(
            DedupHash.hash(card, amount, instant, token),
            DedupHash.hash(card, amount + 1, instant, token),
        )
    }

    @Test
    fun hash_differingInstant_changesHash() {
        assertNotEquals(
            DedupHash.hash(card, amount, instant, token),
            DedupHash.hash(card, amount, instant + 1, token),
        )
    }

    @Test
    fun hash_differingMerchantToken_changesHash() {
        assertNotEquals(
            DedupHash.hash(card, amount, instant, token),
            DedupHash.hash(card, amount, instant, "starbucks"),
        )
    }

    @Test
    fun hash_nullCard_treatedAsEmptyString_isStable() {
        // Two null-card calls must collide on each other but differ from a real card.
        val withNull = DedupHash.hash(null, amount, instant, token)
        val withNullAgain = DedupHash.hash(null, amount, instant, token)
        val withCard = DedupHash.hash(card, amount, instant, token)
        assertEquals(withNull, withNullAgain)
        assertNotEquals(withNull, withCard)
    }

    @Test
    fun hash_merchantToken_isCaseInsensitive() {
        // Implementation lowercases the token before hashing.
        assertEquals(
            DedupHash.hash(card, amount, instant, "Carrefour"),
            DedupHash.hash(card, amount, instant, "CARREFOUR"),
        )
    }
}
