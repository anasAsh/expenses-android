package com.anasexpenses.budget.sms

import android.content.Intent
import android.provider.Telephony

object SmsIntentReader {
    /**
     * Returns the body(s) of an SMS intent. A long SMS (especially Arabic, which uses 16-bit
     * UCS-2 and caps at ~70 chars/part) arrives split into multiple PDUs; the framework groups
     * them under one broadcast and returns them via [Telephony.Sms.Intents.getMessagesFromIntent]
     * in order. We concatenate them into a single logical body — anything else would feed
     * fragments to the regex parser and they'd all fail to match.
     */
    fun bodiesFrom(intent: Intent): List<String> {
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return emptyList()
        if (messages.isEmpty()) return emptyList()
        val body = messages.joinToString(separator = "") { it?.messageBody.orEmpty() }.trim()
        return if (body.isNotEmpty()) listOf(body) else emptyList()
    }
}
