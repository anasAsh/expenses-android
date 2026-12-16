package com.anasexpenses.budget.sms

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony
import com.anasexpenses.budget.data.IncomingSms
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Optional 60-day inbox scan (PRD §4.0) — READ_SMS required. */
@Singleton
class SmsInboxBackfill @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * Likely bank SMS from the last [maxDays], each with the time it was sent so that bodies
     * without a timestamp keep their real date and dedup against the live-ingested copy.
     */
    fun collectRecentBankSms(maxDays: Long = 60): List<IncomingSms> {
        val resolver: ContentResolver = context.contentResolver
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(maxDays)
        val uri: Uri = Telephony.Sms.Inbox.CONTENT_URI
        val projection = arrayOf(Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT)
        val cursor: Cursor? = resolver.query(
            uri,
            projection,
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(cutoff.toString()),
            "${Telephony.Sms.DATE} DESC",
        )
        val out = ArrayList<IncomingSms>()
        cursor?.use { c ->
            val bodyIdx = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIdx = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val dateSentIdx = c.getColumnIndex(Telephony.Sms.DATE_SENT)
            while (c.moveToNext()) {
                val body = c.getString(bodyIdx) ?: continue
                if (ArabBankSmsFilter.likelyArabBankTrx(body)) {
                    // DATE_SENT is the service-centre timestamp the live receiver also sees.
                    val sentAt = if (dateSentIdx >= 0) c.getLong(dateSentIdx) else 0L
                    out.add(IncomingSms(body, sentAt.takeIf { it > 0L } ?: c.getLong(dateIdx)))
                }
            }
        }
        return out
    }
}
