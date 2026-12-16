package com.anasexpenses.budget.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CurrencyToJodConverterTest {

    @Test
    fun toMilliJod_jod_passthrough() {
        assertEquals(12_410L, CurrencyToJodConverter.toMilliJod(12_410L, "JOD"))
    }

    @Test
    fun toMilliJod_usd_convertsWithStaticRate() {
        assertEquals(7_445L, CurrencyToJodConverter.toMilliJod(10_500L, "USD"))
    }

    @Test
    fun toMilliJod_unsupportedCurrency_returnsNull() {
        assertNull(CurrencyToJodConverter.toMilliJod(10_000L, "XYZ"))
    }

    @Test
    fun mentionsForeignCurrency_detectsSupportedNonJodCodesOnly() {
        assertTrue(CurrencyToJodConverter.mentionsForeignCurrency("from APPLE.COM for USD 10.500 on"))
        assertFalse(CurrencyToJodConverter.mentionsForeignCurrency("from CARREFOUR AMMAN for JOD 55.000 on"))
        assertFalse(CurrencyToJodConverter.mentionsForeignCurrency("from EUROMART for JOD 5.000 on"))
        assertFalse(CurrencyToJodConverter.mentionsForeignCurrency(null))
    }
}
