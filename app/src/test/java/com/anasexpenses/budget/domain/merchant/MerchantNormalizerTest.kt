package com.anasexpenses.budget.domain.merchant

import org.junit.Assert.assertEquals
import org.junit.Test

class MerchantNormalizerTest {
    @Test
    fun merchantToken_stripsNonAlphanumeric() {
        assertEquals("talabat", MerchantNormalizer.merchantToken("TALABAT.COM"))
        assertEquals("talabat", MerchantNormalizer.merchantToken("Talabat"))
    }

    @Test
    fun merchantToken_arabicNames_keepDistinctTokens() {
        assertEquals("كليك", MerchantNormalizer.merchantToken("كليك"))
        assertEquals("مطعمهاشم", MerchantNormalizer.merchantToken("مطعم هاشم"))
    }

    @Test
    fun merchantToken_mixedScript_keepsLatinTokenUnchanged() {
        assertEquals("atm", MerchantNormalizer.merchantToken("ATM عمان"))
    }

    @Test
    fun merchantToken_noLettersOrDigits_isUnknown() {
        assertEquals(MerchantNormalizer.UNKNOWN_TOKEN, MerchantNormalizer.merchantToken(" *** "))
    }
}
