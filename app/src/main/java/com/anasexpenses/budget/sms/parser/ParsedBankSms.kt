package com.anasexpenses.budget.sms.parser

sealed interface ParseOutcome {
    data class Success(val fields: ParsedBankSms, val confidence: Float) : ParseOutcome
    data object NoMatch : ParseOutcome
    data class Failure(val reason: String) : ParseOutcome
}

data class ParsedBankSms(
    val cardLast4: String,
    val merchantRaw: String,
    val amountMilliJod: Long,
    val currency: String,
    val dateEpochDay: Long,
    val timeSecondOfDay: Int,
    /**
     * True when the SMS represents a transfer between two of the user's own accounts
     * (e.g. ATM/POS cash withdrawal from a bank account). Repository routes these to the
     * default cash account as the transfer destination, skipping category resolution.
     */
    val isTransfer: Boolean = false,
)
