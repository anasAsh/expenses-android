package com.anasexpenses.budget.domain.merchant

/** PRD §4.2: merchant display + rule token (e.g. TALABAT.COM → talabat). */
object MerchantNormalizer {
    /** Token for merchants with no letters or digits at all; never used as a rule key. */
    const val UNKNOWN_TOKEN = "unknown"

    fun normalizedMerchant(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    /**
     * Canonical token for [RuleEntity.merchant_token] — lowercase alnum only.
     * Strips common domain suffixes before stripping punctuation so `TALABAT.COM` → `talabat`.
     * Names with no Latin letters or digits (Arabic merchants) keep their own letters instead,
     * so each gets a distinct token rather than all collapsing into [UNKNOWN_TOKEN].
     */
    fun merchantToken(raw: String): String {
        var s = raw.lowercase().trim()
        s = s.replace(Regex("\\.(com|net|jo|org)\\b"), "")
        return s.replace(Regex("[^a-z0-9]"), "")
            .ifEmpty { s.replace(Regex("[^\\p{L}\\p{N}]"), "") }
            .ifEmpty { UNKNOWN_TOKEN }
    }
}
