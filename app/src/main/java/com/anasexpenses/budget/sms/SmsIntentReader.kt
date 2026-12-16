package com.anasexpenses.budget.sms

import android.content.Intent
import android.provider.Telephony
import com.anasexpenses.budget.data.IncomingSms
import java.util.concurrent.TimeUnit
import kotlin.math.abs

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

    /**
     * [bodiesFrom] plus the service-centre timestamp of the first part. A timestamp more than a
     * day away from now is treated as a misconfigured SMSC and dropped (ingest falls back to now).
     */
    fun messagesFrom(intent: Intent, nowMillis: Long = System.currentTimeMillis()): List<IncomingSms> {
        val sentAt = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            ?.firstOrNull()?.timestampMillis
            ?.takeIf { it > 0L && abs(nowMillis - it) < TimeUnit.DAYS.toMillis(1) }
        return bodiesFrom(intent).map { IncomingSms(it, sentAt) }
    }
}
